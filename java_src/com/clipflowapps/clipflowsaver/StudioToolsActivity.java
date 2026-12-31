package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.media.MediaPlayer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StudioToolsActivity extends Activity {
    private static final String MODE_STATUS = "status";
    private static final String MODE_MP3 = "mp3";
    private static final String MODE_TRIM = "trim";
    private static final String MODE_FX = "fx";
    private static final String MODE_VIZ = "viz";
    private static final String MODE_MIX = "mix";

    private static final String FILTER_AUDIO = "audio";
    private static final String FILTER_VIDEO = "video";
    private static final String FILTER_ALL = "all";

    private static final int REQ_PICK_MEDIA = 8851;
    private static final int REQ_MEDIA_PERMS = 8852;
    private static final int REQ_PICK_VIZ_BG = 8853;
    private static final int REQ_PICK_MIX_AUDIO = 8854;

    private static final String PREF_SESSION = "mytube_media_tools_session_v1";
    private static final String K_MODE = "mode";
    private static final String K_TRIM_FILTER = "trim_filter";
    private static final String K_SEARCH = "search_query";
    private static final String K_EDIT_ACTIVE = "edit_active";
    private static final String K_EDIT_MODE = "edit_mode";
    private static final String K_EDIT_PATH = "edit_path";
    private static final String K_EDIT_NAME = "edit_name";
    private static final String K_EDIT_DEL = "edit_del_after";
    private static final String K_TRIM_START_MS = "trim_start_ms";
    private static final String K_TRIM_END_MS = "trim_end_ms";

    private static class MediaEntry {
        final String name;
        final String folder;
        final long size;
        final long modified;
        final File file;
        final Uri uri;
        final boolean isAudio;
        final String cacheKey;

        MediaEntry(String nm, String fld, long sz, long mod, File f, Uri u, boolean aud) {
            name = nm;
            folder = fld;
            size = sz;
            modified = mod;
            file = f;
            uri = u;
            isAudio = aud;
            cacheKey = (u != null ? u.toString() : (f != null ? f.getAbsolutePath() : nm)) + "_" + sz;
        }
    }

    // Finger-draggable Dual-Thumb Range Cutter View
    private static class RangeCutterView extends View {
        interface Listener {
            void onRangeChanged(long startMs, long endMs, boolean isStartThumb, boolean fromUser);
        }

        private long durationMs = 30000L;
        private long startMs = 0L;
        private long endMs = 30000L;
        private long playheadMs = 0L;
        private int activeThumb = 0; // 0=none, 1=start, 2=end
        private Listener listener;

        private final Paint trackBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint startThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint endThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;

        RangeCutterView(Context ctx) {
            super(ctx);
            d = ctx.getResources().getDisplayMetrics().density;
            trackBg.setColor(Color.parseColor("#2B3548"));
            activePaint.setColor(Color.parseColor("#8E24AA"));
            startThumbPaint.setColor(Color.parseColor("#00E676"));
            endThumbPaint.setColor(Color.parseColor("#FF7043"));
            playPaint.setColor(Color.WHITE);
            playPaint.setStrokeWidth(2.5f * d);
            borderPaint.setColor(Color.WHITE);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(2f * d);
        }

        void setData(long durMs, long sMs, long eMs, Listener l) {
            durationMs = Math.max(2000L, durMs);
            startMs = Math.max(0L, Math.min(sMs, durationMs - 1000L));
            endMs = Math.max(startMs + 1000L, Math.min(eMs, durationMs));
            playheadMs = startMs;
            listener = l;
            invalidate();
        }

        void setRange(long sMs, long eMs) {
            startMs = Math.max(0L, Math.min(sMs, durationMs - 1000L));
            endMs = Math.max(startMs + 1000L, Math.min(eMs, durationMs));
            invalidate();
        }

        void setPlayhead(long ms) {
            playheadMs = Math.max(0L, Math.min(ms, durationMs));
            invalidate();
        }

        private float pad() { return 18f * d; }

        private float msToX(long ms) {
            float p = pad();
            float usable = Math.max(1f, getWidth() - 2f * p);
            return p + (usable * ms / (float) durationMs);
        }

        private long xToMs(float x) {
            float p = pad();
            float usable = Math.max(1f, getWidth() - 2f * p);
            float ratio = Math.max(0f, Math.min(1f, (x - p) / usable));
            return (long) (ratio * durationMs);
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float cy = getHeight() / 2f;
            float p = pad();
            float barH = 10f * d;
            RectF bg = new RectF(p, cy - barH / 2f, getWidth() - p, cy + barH / 2f);
            c.drawRoundRect(bg, 5f * d, 5f * d, trackBg);

            float sx = msToX(startMs);
            float ex = msToX(endMs);
            RectF sel = new RectF(sx, cy - barH / 2f, ex, cy + barH / 2f);
            c.drawRoundRect(sel, 5f * d, 5f * d, activePaint);

            float px = msToX(playheadMs);
            c.drawLine(px, cy - 16f * d, px, cy + 16f * d, playPaint);

            float r = 13f * d;
            c.drawCircle(sx, cy, r, startThumbPaint);
            c.drawCircle(sx, cy, r, borderPaint);
            c.drawCircle(ex, cy, r, endThumbPaint);
            c.drawCircle(ex, cy, r, borderPaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float x = ev.getX();
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float sx = msToX(startMs);
                float ex = msToX(endMs);
                float ds = Math.abs(x - sx);
                float de = Math.abs(x - ex);
                activeThumb = (ds <= de) ? 1 : 2;
                updateFromX(x);
                return true;
            } else if (act == MotionEvent.ACTION_MOVE) {
                updateFromX(x);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                activeThumb = 0;
                return true;
            }
            return super.onTouchEvent(ev);
        }

        private void updateFromX(float x) {
            long ms = xToMs(x);
            if (activeThumb == 1) {
                startMs = Math.max(0L, Math.min(ms, endMs - 1000L));
                playheadMs = startMs;
                invalidate();
                if (listener != null) listener.onRangeChanged(startMs, endMs, true, true);
            } else if (activeThumb == 2) {
                endMs = Math.min(durationMs, Math.max(ms, startMs + 1000L));
                playheadMs = endMs;
                invalidate();
                if (listener != null) listener.onRangeChanged(startMs, endMs, false, true);
            }
        }
    }

    private String mode = MODE_STATUS;
    private String trimFilter = FILTER_AUDIO;
    private String searchQuery = "";
    private String ffmpegBin = "";
    private String libDir = "";
    private volatile String lastFfmpegErr = "";
    private volatile WorkProgressHandle activeWorkHandle = null;

    private Button tabStatus, tabMp3, tabTrim, tabFx, tabViz, tabMix;
    private android.webkit.ValueCallback<Object[]> mixAudioCallback = null;
    private android.webkit.ValueCallback<File> vizBgCallback = null;
    private LinearLayout filterRow;
    private Button fltAudio, fltVideo, fltAll;
    private Button permBtn;
    private EditText searchEt;
    private TextView descTv, countTv;
    private static final int STA_PAGE_SIZE = 60;
    private int staVisibleLimit = STA_PAGE_SIZE;
    private boolean staLoadMoreQueued = false;
    private String staLastStateKey = "";
    private android.widget.ListView staListView;
    private android.widget.BaseAdapter staAdapter;
    private TextView staEmptyTv;
    private LinearLayout staFooterBox;
    private Button staFooterBtn;
    private final List<MediaEntry> staFullShown = new ArrayList<>();
    private final List<MediaEntry> staVisibleRows = new ArrayList<>();
    private LinearLayout listLayout;
    private Dialog activeEditDialog = null;

    private final List<MediaEntry> mediaList = new ArrayList<>();
    private final LruCache<String, Bitmap> thumbCache = new LruCache<>(80);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService scanPool = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbPool = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private SharedPreferences sp() {
        return getSharedPreferences(PREF_SESSION, MODE_PRIVATE);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ffmpegBin = getIntent() != null && getIntent().getStringExtra("ffmpeg_bin") != null
            ? getIntent().getStringExtra("ffmpeg_bin") : "";
        libDir = getIntent() != null && getIntent().getStringExtra("lib_dir") != null
            ? getIntent().getStringExtra("lib_dir") : "";
        resolveFfmpegFallback();

        SharedPreferences p = sp();
        mode = p.getString(K_MODE, MODE_STATUS);
        trimFilter = p.getString(K_TRIM_FILTER, FILTER_AUDIO);
        searchQuery = p.getString(K_SEARCH, "");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(dp(12), dp(16), dp(12), dp(12));

        TextView title = new TextView(this);
        title.setText("Media Tools");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        root.addView(title);

        descTv = new TextView(this);
        descTv.setTextColor(Color.parseColor("#9FB0C3"));
        descTv.setTextSize(12);
        descTv.setPadding(0, dp(4), 0, dp(8));
        root.addView(descTv);

        android.widget.HorizontalScrollView tabScroll = new android.widget.HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabStatus = makeBtn("30s Status", "#1976D2");
        tabMp3 = makeBtn("Vid → MP3", "#1C2331");
        tabTrim = makeBtn("Trim / Ring", "#1C2331");
        tabFx = makeBtn("Pro FX", "#1C2331");
        tabViz = makeBtn("Visualizer", "#1C2331");
        tabMix = makeBtn("Audio Mix", "#1C2331");

        Button[] allTabs = new Button[]{tabStatus, tabMp3, tabTrim, tabFx, tabViz, tabMix};
        String[] tabModes = new String[]{MODE_STATUS, MODE_MP3, MODE_TRIM, MODE_FX, MODE_VIZ, MODE_MIX};
        for (int i = 0; i < allTabs.length; i++) {
            final String tm = tabModes[i];
            Button tb = allTabs[i];
            tb.setTextSize(12f);
            tb.setSingleLine(true);
            tb.setPadding(dp(13), 0, dp(13), 0);
            tb.setOnClickListener(v -> switchMode(tm));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            if (i > 0) tlp.setMargins(dp(6), 0, 0, 0);
            tabs.addView(tb, tlp);
        }
        tabScroll.addView(tabs);
        root.addView(tabScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

        Button pickGalleryBtn = makeBtn("+ Gallery / Apps / File Manager Se Chuno", "#00695C");
        pickGalleryBtn.setOnClickListener(v -> openRelatedAppsChooser());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        plp.setMargins(0, dp(10), 0, dp(6));
        root.addView(pickGalleryBtn, plp);

        permBtn = makeBtn("Storage / Audio Permission Allow Karo (Sab Files Dekhne Ke Liye)", "#B71C1C");
        permBtn.setTextSize(11);
        permBtn.setVisibility(View.GONE);
        permBtn.setOnClickListener(v -> requestMediaPermissions(true));
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38));
        prlp.setMargins(0, 0, 0, dp(6));
        root.addView(permBtn, prlp);

        filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        fltAudio = makeBtn("All Audio", "#7B1FA2");
        fltVideo = makeBtn("Videos", "#1C2331");
        fltAll = makeBtn("Sabhi", "#1C2331");
        fltAudio.setOnClickListener(v -> setTrimFilter(FILTER_AUDIO));
        fltVideo.setOnClickListener(v -> setTrimFilter(FILTER_VIDEO));
        fltAll.setOnClickListener(v -> setTrimFilter(FILTER_ALL));
        filterRow.addView(fltAudio, new LinearLayout.LayoutParams(0, dp(34), 1f));
        LinearLayout.LayoutParams flp2 = new LinearLayout.LayoutParams(0, dp(34), 1f);
        flp2.setMargins(dp(6), 0, 0, 0);
        filterRow.addView(fltVideo, flp2);
        LinearLayout.LayoutParams flp3 = new LinearLayout.LayoutParams(0, dp(34), 1f);
        flp3.setMargins(dp(6), 0, 0, 0);
        filterRow.addView(fltAll, flp3);
        LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        frlp.setMargins(0, 0, 0, dp(6));
        root.addView(filterRow, frlp);

        searchEt = new EditText(this);
        searchEt.setHint("File ya gaana search karein...");
        searchEt.setHintTextColor(Color.parseColor("#78909C"));
        searchEt.setTextColor(Color.WHITE);
        searchEt.setTextSize(13);
        searchEt.setSingleLine(true);
        searchEt.setText(searchQuery);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(Color.parseColor("#18202C"));
        sbg.setCornerRadius(dp(8));
        searchEt.setBackground(sbg);
        searchEt.setPadding(dp(12), dp(8), dp(12), dp(8));
        searchEt.addTextChangedListener(new TextWatcher() {
            private final android.os.Handler _staDebH = new android.os.Handler(android.os.Looper.getMainLooper());
            private Runnable _staDebR;
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim() : "";
                if (_staDebR != null) _staDebH.removeCallbacks(_staDebR);
                if (searchQuery.isEmpty()) {
                    sp().edit().putString(K_SEARCH, searchQuery).apply();
                    renderFilteredList();
                } else {
                    _staDebR = () -> {
                        sp().edit().putString(K_SEARCH, searchQuery).apply();
                        renderFilteredList();
                    };
                    _staDebH.postDelayed(_staDebR, 160L);
                }
            }
        });
        LinearLayout.LayoutParams selp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38));
        selp.setMargins(0, 0, 0, dp(4));
        root.addView(searchEt, selp);

        countTv = new TextView(this);
        countTv.setTextColor(Color.parseColor("#8FA3B8"));
        countTv.setTextSize(11);
        countTv.setPadding(dp(2), dp(2), dp(2), dp(4));
        root.addView(countTv);

        FrameLayout listHost = new FrameLayout(this);
        staListView = new android.widget.ListView(this);
        staListView.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        staListView.setDividerHeight(dp(7));
        staListView.setPadding(0, dp(2), 0, dp(10));
        staListView.setClipToPadding(false);

        staFooterBox = new LinearLayout(this);
        staFooterBox.setOrientation(LinearLayout.VERTICAL);
        staFooterBox.setPadding(0, dp(4), 0, dp(10));
        staFooterBox.setLayoutParams(new android.widget.AbsListView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        staFooterBtn = makeBtn("Aur Files Dikhao", "#1976D2");
        staFooterBtn.setTextSize(12f);
        staFooterBtn.setVisibility(View.GONE);
        staFooterBtn.setOnClickListener(v -> loadMoreStaRows());
        staFooterBox.addView(staFooterBtn, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));
        staListView.addFooterView(staFooterBox, null, false);

        staAdapter = createStaAdapter();
        staListView.setAdapter(staAdapter);
        staListView.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {}
            @Override public void onScroll(android.widget.AbsListView view, int first, int vis, int tot) {
                if (!staLoadMoreQueued && tot > 0 && (first + vis) >= (tot - 3) && staVisibleLimit < staFullShown.size()) {
                    staLoadMoreQueued = true;
                    staListView.post(() -> { staLoadMoreQueued = false; loadMoreStaRows(); });
                }
            }
        });
        listHost.addView(staListView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        staEmptyTv = new TextView(this);
        staEmptyTv.setTextColor(Color.parseColor("#90A4AE"));
        staEmptyTv.setGravity(Gravity.CENTER);
        staEmptyTv.setPadding(dp(14), dp(36), dp(14), dp(14));
        staEmptyTv.setVisibility(View.GONE);
        listHost.addView(staEmptyTv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(listHost, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> confirmExitMediaTools());
        root.addView(closeBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        setContentView(root);
        ThemeSyncManager.attachLiveThemeObserver(this, root);
        requestMediaPermissions(false);
        switchMode(mode);
        mainHandler.postDelayed(this::restoreActiveEditIfAny, 280L);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePermBanner();
    }

    @Override
    public void onBackPressed() {
        confirmExitMediaTools();
    }

    @Override
    protected void onDestroy() {
        try {
            if (activeEditDialog != null && activeEditDialog.isShowing()) activeEditDialog.dismiss();
        } catch (Throwable ignored) {}
        try { worker.shutdownNow(); } catch (Throwable ignored) {}
        try { scanPool.shutdownNow(); } catch (Throwable ignored) {}
        try { thumbCache.evictAll(); } catch (Throwable ignored) {}
        try { thumbPool.shutdownNow(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private void confirmExitMediaTools() {
        boolean hasEdit = sp().getBoolean(K_EDIT_ACTIVE, false);
        String msg = hasEdit
            ? "Aapki editing abhi chalu hai.\n\n'Exit' dabane par hi Media Tools band hoga aur last editing hat jayegi."
            : "Kya aap Media Tools ko poori tarah band karna chahte hain?";
        new AlertDialog.Builder(this)
            .setTitle("Media Tools Exit Warning")
            .setMessage(msg)
            .setPositiveButton("Exit", (d, w) -> {
                clearActiveEditSession(true);
                sp().edit().remove(K_SEARCH).apply();
                finish();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void saveActiveEditSession(String editMode, File srcFile, String dispName, boolean delAfter, long startMs, long endMs) {
        sp().edit()
            .putBoolean(K_EDIT_ACTIVE, true)
            .putString(K_EDIT_MODE, editMode)
            .putString(K_EDIT_PATH, srcFile.getAbsolutePath())
            .putString(K_EDIT_NAME, dispName)
            .putBoolean(K_EDIT_DEL, delAfter)
            .putLong(K_TRIM_START_MS, startMs)
            .putLong(K_TRIM_END_MS, endMs)
            .apply();
    }

    private void clearActiveEditSession(boolean deleteTempIfNeeded) {
        SharedPreferences p = sp();
        if (deleteTempIfNeeded && p.getBoolean(K_EDIT_DEL, false)) {
            String path = p.getString(K_EDIT_PATH, "");
            if (path != null && !path.isEmpty()) {
                try {
                    File f = new File(path);
                    if (f.exists() && f.getAbsolutePath().startsWith(getCacheDir().getAbsolutePath())) f.delete();
                } catch (Throwable ignored) {}
            }
        }
        p.edit()
            .putBoolean(K_EDIT_ACTIVE, false)
            .remove(K_EDIT_MODE)
            .remove(K_EDIT_PATH)
            .remove(K_EDIT_NAME)
            .remove(K_EDIT_DEL)
            .remove(K_TRIM_START_MS)
            .remove(K_TRIM_END_MS)
            .apply();
    }

    private void restoreActiveEditIfAny() {
        if (isFinishing()) return;
        SharedPreferences p = sp();
        if (!p.getBoolean(K_EDIT_ACTIVE, false)) return;
        String path = p.getString(K_EDIT_PATH, "");
        String name = p.getString(K_EDIT_NAME, "");
        String emode = p.getString(K_EDIT_MODE, mode);
        boolean delAfter = p.getBoolean(K_EDIT_DEL, false);
        long savedStartMs = p.getLong(K_TRIM_START_MS, 0L);
        long savedEndMs = p.getLong(K_TRIM_END_MS, -1L);
        if (path == null || path.isEmpty()) { clearActiveEditSession(false); return; }
        File f = new File(path);
        if (!f.exists() || f.length() == 0) { clearActiveEditSession(false); return; }
        if (!emode.equals(mode)) switchMode(emode);
        Toast.makeText(this, "Last editing wapis chalu ho gayi!", Toast.LENGTH_SHORT).show();
        handleSelectedFile(f, name.isEmpty() ? f.getName() : name, delAfter, savedStartMs, savedEndMs);
    }

    private boolean hasAllMediaPerms() {
        if (Build.VERSION.SDK_INT < 23) return true;
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission("android.permission.READ_MEDIA_AUDIO") == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission("android.permission.READ_MEDIA_VIDEO") == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") == PackageManager.PERMISSION_GRANTED;
    }

    private void updatePermBanner() {
        if (permBtn != null) permBtn.setVisibility(hasAllMediaPerms() ? View.GONE : View.VISIBLE);
    }

    private void requestMediaPermissions(boolean openSettingsIfBlocked) {
        if (Build.VERSION.SDK_INT < 23 || hasAllMediaPerms()) { updatePermBanner(); return; }
        String[] perms = Build.VERSION.SDK_INT >= 33
            ? new String[]{"android.permission.READ_MEDIA_AUDIO", "android.permission.READ_MEDIA_VIDEO"}
            : new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
        try {
            requestPermissions(perms, REQ_MEDIA_PERMS);
        } catch (Throwable t) {
            if (openSettingsIfBlocked) {
                try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Throwable ignored) {}
            }
        }
        updatePermBanner();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MEDIA_PERMS) {
            updatePermBanner();
            scanFilesAndRender();
        }
    }

    private void resolveFfmpegFallback() {
        if (ffmpegBin != null && !ffmpegBin.isEmpty() && new File(ffmpegBin).exists()) return;
        String nd = getApplicationInfo() != null ? getApplicationInfo().nativeLibraryDir : "";
        if (nd != null && !nd.isEmpty()) {
            File dir = new File(nd);
            String[] cands = new String[]{"libffmpeg.so", "libffmpeg_bin.so", "libffmpeg_exec.so", "ffmpeg"};
            for (String c : cands) {
                File f = new File(dir, c);
                if (f.exists()) { ffmpegBin = f.getAbsolutePath(); libDir = nd; return; }
            }
            File[] all = dir.listFiles();
            if (all != null) {
                for (File f : all) {
                    if (f != null && f.isFile() && f.getName().toLowerCase(Locale.US).contains("ffmpeg")) {
                        ffmpegBin = f.getAbsolutePath();
                        libDir = nd;
                        return;
                    }
                }
            }
        }
        File fdir = getFilesDir();
        if (fdir != null) {
            File ff = findFfmpegInDir(fdir, 0);
            if (ff != null) ffmpegBin = ff.getAbsolutePath();
        }
    }

    private File findFfmpegInDir(File d, int depth) {
        if (d == null || !d.exists() || depth > 3) return null;
        File[] list = d.listFiles();
        if (list == null) return null;
        for (File f : list) {
            if (f == null) continue;
            if (f.isFile() && f.getName().toLowerCase(Locale.US).contains("ffmpeg") && f.canExecute()) return f;
            if (f.isDirectory()) {
                File sub = findFfmpegInDir(f, depth + 1);
                if (sub != null) return sub;
            }
        }
        return null;
    }

    private Button makeBtn(String txt, String hex) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTextSize(12);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(hex));
        gd.setCornerRadius(dp(8));
        b.setBackground(gd);
        return b;
    }

    private void setBtnHex(Button b, String hex) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(hex));
        gd.setCornerRadius(dp(8));
        b.setBackground(gd);
    }

    private void switchMode(String m) {
        mode = m;
        sp().edit().putString(K_MODE, m).apply();
        setBtnHex(tabStatus, MODE_STATUS.equals(m) ? "#1976D2" : "#1C2331");
        setBtnHex(tabMp3, MODE_MP3.equals(m) ? "#2E7D32" : "#1C2331");
        setBtnHex(tabTrim, MODE_TRIM.equals(m) ? "#7B1FA2" : "#1C2331");
        setBtnHex(tabFx, MODE_FX.equals(m) ? "#C2185B" : "#1C2331");
        setBtnHex(tabViz, MODE_VIZ.equals(m) ? "#00838F" : "#1C2331");
        setBtnHex(tabMix, MODE_MIX.equals(m) ? "#4527A0" : "#1C2331");

        boolean dualMedia = MODE_TRIM.equals(m) || MODE_FX.equals(m) || MODE_VIZ.equals(m);
        filterRow.setVisibility(dualMedia ? View.VISIBLE : View.GONE);
        updateFilterButtons();

        if (MODE_STATUS.equals(m)) {
            descTv.setText("Video preview dekhein, 30s WhatsApp Status clips ya apni marzi ka custom video cut banayein.");
        } else if (MODE_MP3.equals(m)) {
            descTv.setText("Video preview dekhein aur turant high-quality MP3/Audio gaane mein badlein.");
        } else if (MODE_FX.equals(m)) {
            descTv.setText("Hi-Fi Studio FX: Slowed+Reverb, 8D Audio, Lofi, Pitch/Speed, Voice Cleaner aur -14 LUFS Mastering.");
        } else if (MODE_VIZ.equals(m)) {
            descTv.setText("MP3 → HD Visualizer Video Maker: Audio + Photo se live beat-reactive Reel (9:16) ya YouTube (16:9) HD video banayein.");
        } else if (MODE_MIX.equals(m)) {
            descTv.setText("Video Audio Mixer & BGM Swap: Video ki awaaz mute ya kam karke koi bhi MP3 song live mix aur fade-in/out ke saath jodein.");
        } else {
            descTv.setText("Pro Studio Trimmer: Audio aur Video dono ko filmstrip/waveform se exact cut karein.");
        }
        scanFilesAndRender();
    }

    private void setTrimFilter(String flt) {
        trimFilter = flt;
        sp().edit().putString(K_TRIM_FILTER, flt).apply();
        updateFilterButtons();
        renderFilteredList();
    }

    private void updateFilterButtons() {
        setBtnHex(fltAudio, FILTER_AUDIO.equals(trimFilter) ? "#7B1FA2" : "#1C2331");
        setBtnHex(fltVideo, FILTER_VIDEO.equals(trimFilter) ? "#1976D2" : "#1C2331");
        setBtnHex(fltAll, FILTER_ALL.equals(trimFilter) ? "#00695C" : "#1C2331");
    }

    // Tool-specific Native Chooser showing ALL related apps (Video apps / Audio apps / File Manager)
    private void openRelatedAppsChooser() {
        try {
            if ((MODE_TRIM.equals(mode) || MODE_FX.equals(mode) || MODE_VIZ.equals(mode)) && FILTER_AUDIO.equals(trimFilter)) {
                Intent getAud = new Intent(Intent.ACTION_GET_CONTENT);
                getAud.addCategory(Intent.CATEGORY_OPENABLE);
                getAud.setType("audio/*");
                Intent pickAud = new Intent(Intent.ACTION_PICK, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
                Intent chooser = Intent.createChooser(getAud, "Audio Apps / Music / File Manager Chunein");
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{pickAud});
                startActivityForResult(chooser, REQ_PICK_MEDIA);
            } else if ((MODE_TRIM.equals(mode) || MODE_FX.equals(mode) || MODE_VIZ.equals(mode)) && FILTER_ALL.equals(trimFilter)) {
                Intent getAny = new Intent(Intent.ACTION_GET_CONTENT);
                getAny.addCategory(Intent.CATEGORY_OPENABLE);
                getAny.setType("*/*");
                getAny.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"});
                Intent pickVid = new Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
                pickVid.setType("video/*");
                Intent pickAud = new Intent(Intent.ACTION_PICK, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
                Intent chooser = Intent.createChooser(getAny, "Gallery / Audio Apps / File Manager Chunein");
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{pickVid, pickAud});
                startActivityForResult(chooser, REQ_PICK_MEDIA);
            } else {
                Intent pickVid = new Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
                pickVid.setType("video/*");
                Intent getVid = new Intent(Intent.ACTION_GET_CONTENT);
                getVid.addCategory(Intent.CATEGORY_OPENABLE);
                getVid.setType("video/*");
                Intent chooser = Intent.createChooser(pickVid, "Gallery / Photos / Video Apps / File Manager Chunein");
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{getVid});
                startActivityForResult(chooser, REQ_PICK_MEDIA);
            }
        } catch (Throwable t) {
            try {
                Intent fb = new Intent(Intent.ACTION_GET_CONTENT);
                fb.addCategory(Intent.CATEGORY_OPENABLE);
                fb.setType((MODE_TRIM.equals(mode) || MODE_FX.equals(mode) || MODE_VIZ.equals(mode)) ? "*/*" : "video/*");
                startActivityForResult(Intent.createChooser(fb, "App Chunein"), REQ_PICK_MEDIA);
            } catch (Throwable ignored) {
                Toast.makeText(this, "Picker open nahi ho paya", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void scanFilesAndRender() {
        countTv.setText("Files scan ho rahi hain...");
        final boolean includeAudio = (MODE_TRIM.equals(mode) || MODE_FX.equals(mode) || MODE_VIZ.equals(mode));
        scanPool.execute(() -> {
            List<MediaEntry> found = new ArrayList<>();
            Set<String> seen = new HashSet<>();

            if (includeAudio) {
                queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, seen, found, 500);
            }
            queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, false, seen, found, 300);

            File extRoot = Environment.getExternalStorageDirectory();
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File[] dirs = new File[]{
                new File(dl, "MyTube"), dl,
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES),
                new File(extRoot, "Recordings"),
                new File(extRoot, "MIUI/sound_recorder"),
                new File(extRoot, "Audio"),
                new File(extRoot, "YMusic"),
                new File(extRoot, "Snaptube"),
                new File(extRoot, "larkplayer"),
                new File(extRoot, "WhatsApp/Media/WhatsApp Audio"),
                new File(extRoot, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio"),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera")
            };
            for (File d : dirs) {
                if (d != null && d.exists() && d.isDirectory()) collectDirectFiles(d, includeAudio, 0, seen, found);
            }
            final java.util.Set<String> lkKeys = PrivateLockerActivity.getLockedKeysSnapshot(this);
            final java.util.Set<String> lkNames = PrivateLockerActivity.getLockedFileNamesSnapshot(this);
            found.removeIf(m -> (m.file != null && PrivateLockerActivity.isFileHiddenByLocker(lkKeys, lkNames, m.file))
                || (m.name != null && (m.name.toLowerCase(Locale.US).startsWith("vplay_") || lkNames.contains(m.name.toLowerCase(Locale.US)))));
            Collections.sort(found, (a, b) -> Long.compare(b.modified, a.modified));

            mainHandler.post(() -> {
                if (isFinishing()) return;
                mediaList.clear();
                mediaList.addAll(found);
                renderFilteredList();
            });
        });
    }

    private void collectDirectFiles(File dir, boolean includeAudio, int depth, Set<String> seen, List<MediaEntry> out) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || depth > 2 || out.size() > 900) return;
        if (new File(dir, ".nomedia").exists()) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f == null || f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                String dn = f.getName();
                if (".locker".equalsIgnoreCase(dn) || ".RecycleBin".equalsIgnoreCase(dn) || "Android".equals(dn)) continue;
                collectDirectFiles(f, includeAudio, depth + 1, seen, out);
            } else if (f.isFile() && f.length() > 1024) {
                String low = f.getName().toLowerCase(Locale.US);
                boolean isVid = low.endsWith(".mp4") || low.endsWith(".mkv") || low.endsWith(".webm") || low.endsWith(".mov") || low.endsWith(".3gp");
                boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav") || low.endsWith(".aac")
                    || low.endsWith(".ogg") || low.endsWith(".opus") || low.endsWith(".flac") || low.endsWith(".amr");
                if (isVid || (includeAudio && isAud)) {
                    String key = f.getName().toLowerCase(Locale.US) + "_" + f.length();
                    if (seen.add(key)) {
                        String fld = f.getParentFile() != null ? f.getParentFile().getName() : "Storage";
                        out.add(new MediaEntry(f.getName(), fld, f.length(), f.lastModified(), f, null, isAud));
                    }
                }
            }
        }
    }

    private void queryMediaStore(Uri contentUri, boolean isAudio, Set<String> seen, List<MediaEntry> out, int maxItems) {
        String[] proj = new String[]{
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.DATA
        };
        try (Cursor c = getContentResolver().query(contentUri, proj, null, null, MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            if (c == null) return;
            int count = 0;
            while (c.moveToNext() && count < maxItems) {
                long id = c.getLong(0);
                String name = c.getString(1);
                long sz = c.getLong(2);
                long modSec = c.getLong(3);
                String dataPath = c.getString(4);
                if (name == null || name.startsWith(".") || sz <= 512) continue;
                if (dataPath != null && (dataPath.contains("/.locker/") || dataPath.contains("/.RecycleBin/"))) continue;
                String key = name.toLowerCase(Locale.US) + "_" + sz;
                if (!seen.add(key)) continue;

                File f = (dataPath != null && !dataPath.isEmpty()) ? new File(dataPath) : null;
                String fld = (f != null && f.getParentFile() != null) ? f.getParentFile().getName() : (isAudio ? "Audio" : "Gallery");
                Uri itemUri = ContentUris.withAppendedId(contentUri, id);
                out.add(new MediaEntry(name, fld, sz, modSec * 1000L, f, itemUri, isAudio));
                count++;
            }
        } catch (Throwable ignored) {}
    }

    private static class StaVH {
        FrameLayout thumbBox;
        ImageView thumbIv;
        TextView iconOv, nm, meta;
        Button actBtn;
    }

    private android.widget.BaseAdapter createStaAdapter() {
        return new android.widget.BaseAdapter() {
            @Override public int getCount() { return staVisibleRows.size(); }
            @Override public Object getItem(int pos) { return staVisibleRows.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                final MediaEntry item = staVisibleRows.get(pos);
                LinearLayout card;
                StaVH vh;
                if (cv instanceof LinearLayout && cv.getTag() instanceof StaVH) {
                    card = (LinearLayout) cv;
                    vh = (StaVH) cv.getTag();
                } else {
                    card = new LinearLayout(StudioToolsActivity.this);
                    card.setOrientation(LinearLayout.HORIZONTAL);
                    card.setGravity(Gravity.CENTER_VERTICAL);
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(Color.parseColor("#1C2331"));
                    bg.setCornerRadius(dp(9));
                    card.setBackground(bg);
                    card.setPadding(dp(8), dp(8), dp(8), dp(8));

                    vh = new StaVH();
                    vh.thumbBox = new FrameLayout(StudioToolsActivity.this);
                    vh.thumbIv = new ImageView(StudioToolsActivity.this);
                    vh.thumbIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    vh.thumbBox.addView(vh.thumbIv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    vh.iconOv = new TextView(StudioToolsActivity.this);
                    vh.iconOv.setTextColor(Color.WHITE);
                    vh.iconOv.setGravity(Gravity.CENTER);
                    vh.thumbBox.addView(vh.iconOv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(52), dp(52));
                    tlp.setMargins(0, 0, dp(10), 0);
                    card.addView(vh.thumbBox, tlp);

                    LinearLayout col = new LinearLayout(StudioToolsActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    vh.nm = new TextView(StudioToolsActivity.this);
                    vh.nm.setTextColor(Color.WHITE);
                    vh.nm.setTextSize(13);
                    vh.nm.setMaxLines(2);
                    vh.nm.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(vh.nm);
                    vh.meta = new TextView(StudioToolsActivity.this);
                    vh.meta.setTextColor(Color.parseColor("#90A4AE"));
                    vh.meta.setTextSize(11);
                    col.addView(vh.meta);
                    card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    vh.actBtn = makeBtn("Trim", "#7B1FA2");
                    vh.actBtn.setTextSize(11);
                    vh.actBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
                    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
                    blp.setMargins(dp(6), 0, 0, 0);
                    card.addView(vh.actBtn, blp);

                    card.setTag(vh);
                }

                GradientDrawable tbg = new GradientDrawable();
                tbg.setColor(Color.parseColor(item.isAudio ? "#311B47" : "#263244"));
                tbg.setCornerRadius(dp(8));
                vh.thumbBox.setBackground(tbg);

                vh.thumbIv.setTag(item.cacheKey);
                vh.thumbIv.setImageDrawable(null);
                vh.iconOv.setText(item.isAudio ? "♪" : "▶");
                vh.iconOv.setTextSize(16);
                loadThumbnailAsync(item, vh.thumbIv, vh.iconOv);
                vh.thumbBox.setOnClickListener(v -> openQuickPreview(item));

                vh.nm.setText(item.name);
                String szTxt = item.size < 1048576L
                    ? String.format(Locale.US, "%.0f KB", item.size / 1024.0)
                    : String.format(Locale.US, "%.1f MB", item.size / 1048576.0);
                vh.meta.setText(item.folder + " • " + szTxt);

                String actTxt = MODE_STATUS.equals(mode) ? "Cut 30s" : (MODE_MP3.equals(mode) ? "To MP3" : (MODE_FX.equals(mode) ? "Pro FX" : (MODE_VIZ.equals(mode) ? "Visualizer" : (MODE_MIX.equals(mode) ? "Audio Mix" : "Trim"))));
                String actHex = MODE_STATUS.equals(mode) ? "#1976D2" : (MODE_MP3.equals(mode) ? "#2E7D32" : (MODE_FX.equals(mode) ? "#C2185B" : (MODE_VIZ.equals(mode) ? "#00838F" : (MODE_MIX.equals(mode) ? "#4527A0" : "#7B1FA2"))));
                vh.actBtn.setText(actTxt);
                GradientDrawable abg = new GradientDrawable();
                abg.setColor(Color.parseColor(actHex));
                abg.setCornerRadius(dp(8));
                vh.actBtn.setBackground(abg);
                vh.actBtn.setOnClickListener(v -> openEntryForAction(item));
                card.setOnClickListener(v -> openEntryForAction(item));
                return card;
            }
        };
    }

    private void loadMoreStaRows() {
        if (staVisibleLimit >= staFullShown.size()) {
            if (staFooterBtn != null) staFooterBtn.setVisibility(View.GONE);
            return;
        }
        staVisibleLimit = Math.min(staFullShown.size(), staVisibleLimit + STA_PAGE_SIZE);
        refreshStaPageSlice();
    }

    private void refreshStaPageSlice() {
        staVisibleRows.clear();
        int end = Math.min(staFullShown.size(), staVisibleLimit);
        for (int i = 0; i < end; i++) staVisibleRows.add(staFullShown.get(i));
        if (staFooterBtn != null) {
            int rem = staFullShown.size() - end;
            if (rem > 0) {
                staFooterBtn.setText("Aur " + Math.min(STA_PAGE_SIZE, rem) + " files dikhao (" + rem + " baki)");
                staFooterBtn.setVisibility(View.VISIBLE);
            } else {
                staFooterBtn.setVisibility(View.GONE);
            }
        }
        if (staAdapter != null) staAdapter.notifyDataSetChanged();
    }

    private void renderFilteredList() {
        long _t0 = android.os.SystemClock.elapsedRealtime();
        String q = searchQuery.toLowerCase(Locale.US);
        int audCount = 0;
        int vidCount = 0;
        List<MediaEntry> shown = new ArrayList<>();

        for (MediaEntry it : mediaList) {
            if (it.isAudio) audCount++; else vidCount++;
            if ((MODE_TRIM.equals(mode) || MODE_FX.equals(mode) || MODE_VIZ.equals(mode))) {
                if (FILTER_AUDIO.equals(trimFilter) && !it.isAudio) continue;
                if (FILTER_VIDEO.equals(trimFilter) && it.isAudio) continue;
            } else {
                if (it.isAudio) continue;
            }
            if (!q.isEmpty()) {
                if (!it.name.toLowerCase(Locale.US).contains(q) && !it.folder.toLowerCase(Locale.US).contains(q)) continue;
            }
            shown.add(it);
        }

        if ((MODE_TRIM.equals(mode) || MODE_FX.equals(mode) || MODE_VIZ.equals(mode))) {
            fltAudio.setText("Audio (" + audCount + ")");
            fltVideo.setText("Video (" + vidCount + ")");
            fltAll.setText("Sabhi (" + (audCount + vidCount) + ")");
        }

        String stateKey = mode + "|" + trimFilter + "|" + q;
        boolean resetPage = !stateKey.equals(staLastStateKey);
        if (resetPage) {
            staLastStateKey = stateKey;
            staVisibleLimit = STA_PAGE_SIZE;
        }

        staFullShown.clear();
        staFullShown.addAll(shown);

        if (shown.isEmpty()) {
            countTv.setText("0 files mili");
            if (staEmptyTv != null) {
                staEmptyTv.setText(hasAllMediaPerms()
                    ? "Koi media file nahi mili. Upar '+ Gallery / Apps / File Manager Se Chuno' par tap karein."
                    : "Poore phone ki files dekhne ke liye upar laal 'Permission Allow Karo' button dabayein.");
                staEmptyTv.setVisibility(View.VISIBLE);
            }
            refreshStaPageSlice();
            return;
        }

        if (staEmptyTv != null) staEmptyTv.setVisibility(View.GONE);
        countTv.setText("Total " + shown.size() + " files mili (Thumbnail tap = Preview)");
        refreshStaPageSlice();
        if (resetPage && staListView != null) staListView.setSelection(0);
        MyTubeLogger.recordLatency(this, "studio_render", android.os.SystemClock.elapsedRealtime() - _t0);
    }

    private LinearLayout buildMediaCard(final MediaEntry item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1C2331"));
        bg.setCornerRadius(dp(9));
        card.setBackground(bg);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cp.setMargins(0, 0, 0, dp(7));
        card.setLayoutParams(cp);

        // Thumbnail Preview box
        FrameLayout thumbBox = new FrameLayout(this);
        GradientDrawable tbg = new GradientDrawable();
        tbg.setColor(Color.parseColor(item.isAudio ? "#311B47" : "#263244"));
        tbg.setCornerRadius(dp(8));
        thumbBox.setBackground(tbg);

        final ImageView thumbIv = new ImageView(this);
        thumbIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbBox.addView(thumbIv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView iconOv = new TextView(this);
        iconOv.setText(item.isAudio ? "♪" : "▶");
        iconOv.setTextColor(Color.WHITE);
        iconOv.setTextSize(16);
        iconOv.setGravity(Gravity.CENTER);
        thumbBox.addView(iconOv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(52), dp(52));
        tlp.setMargins(0, 0, dp(10), 0);
        card.addView(thumbBox, tlp);

        loadThumbnailAsync(item, thumbIv, iconOv);
        thumbBox.setOnClickListener(v -> openQuickPreview(item));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView nm = new TextView(this);
        nm.setText(item.name);
        nm.setTextColor(Color.WHITE);
        nm.setTextSize(13);
        nm.setMaxLines(2);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(nm);

        String szTxt = item.size < 1048576L
            ? String.format(Locale.US, "%.0f KB", item.size / 1024.0)
            : String.format(Locale.US, "%.1f MB", item.size / 1048576.0);
        TextView meta = new TextView(this);
        meta.setText(item.folder + " • " + szTxt);
        meta.setTextColor(Color.parseColor("#90A4AE"));
        meta.setTextSize(11);
        col.addView(meta);
        card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        String actTxt = MODE_STATUS.equals(mode) ? "Cut 30s" : (MODE_MP3.equals(mode) ? "To MP3" : (MODE_FX.equals(mode) ? "Pro FX" : (MODE_VIZ.equals(mode) ? "Visualizer" : (MODE_MIX.equals(mode) ? "Audio Mix" : "Trim"))));
        String actHex = MODE_STATUS.equals(mode) ? "#1976D2" : (MODE_MP3.equals(mode) ? "#2E7D32" : (MODE_FX.equals(mode) ? "#C2185B" : (MODE_VIZ.equals(mode) ? "#00838F" : (MODE_MIX.equals(mode) ? "#4527A0" : "#7B1FA2"))));
        Button btn = makeBtn(actTxt, actHex);
        btn.setTextSize(11);
        btn.setPadding(dp(10), dp(4), dp(10), dp(4));
        btn.setOnClickListener(v -> openEntryForAction(item));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        blp.setMargins(dp(6), 0, 0, 0);
        card.addView(btn, blp);

        card.setOnClickListener(v -> openEntryForAction(item));
        return card;
    }

    private void loadThumbnailAsync(final MediaEntry item, final ImageView iv, final TextView iconOv) {
        Bitmap cached = thumbCache.get(item.cacheKey);
        if (cached != null) {
            iv.setImageBitmap(cached);
            iconOv.setText(item.isAudio ? "" : "▶");
            iconOv.setTextSize(13);
            return;
        }
        iv.setTag(item.cacheKey);
        thumbPool.execute(() -> {
            Bitmap bmp = null;
            try {
                if (Build.VERSION.SDK_INT >= 29 && item.uri != null) {
                    bmp = getContentResolver().loadThumbnail(item.uri, new Size(140, 140), null);
                }
            } catch (Throwable ignored) {}
            if (bmp == null || (!item.isAudio && isMostlyBlackBmp(bmp))) {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    if (item.uri != null) mmr.setDataSource(this, item.uri);
                    else if (item.file != null && item.file.exists()) mmr.setDataSource(item.file.getAbsolutePath());
                    if (item.isAudio) {
                        byte[] art = mmr.getEmbeddedPicture();
                        if (art != null && art.length > 0) bmp = BitmapFactory.decodeByteArray(art, 0, art.length);
                    } else {
                        long durMs = 0L;
                        try {
                            String ds = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                            if (ds != null) durMs = Long.parseLong(ds);
                        } catch (Throwable ignored) {}
                        long[] probes = new long[]{
                            durMs > 12000L ? (durMs * 150L) : 3000000L,
                            5000000L,
                            1000000L,
                            0L
                        };
                        for (long tUs : probes) {
                            Bitmap cand = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                            if (cand != null) {
                                bmp = cand;
                                if (!isMostlyBlackBmp(cand)) break;
                            }
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    try { mmr.release(); } catch (Throwable ignored) {}
                }
            }
            if (bmp != null) {
                if (bmp.getWidth() > 160 || bmp.getHeight() > 160) {
                    bmp = Bitmap.createScaledBitmap(bmp, 120, 120, true);
                }
                thumbCache.put(item.cacheKey, bmp);
                final Bitmap fBmp = bmp;
                mainHandler.post(() -> {
                    if (item.cacheKey.equals(iv.getTag())) {
                        iv.setImageBitmap(fBmp);
                        iconOv.setText(item.isAudio ? "" : "▶");
                        iconOv.setTextSize(13);
                    }
                });
            }
        });
    }

    private void openQuickPreview(final MediaEntry item) {
        final Dialog dlg = new Dialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#121722"));
        root.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView tv = new TextView(this);
        tv.setText(item.name);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(14);
        tv.setMaxLines(2);
        tv.setPadding(0, 0, 0, dp(10));
        root.addView(tv);

        final MediaPlayer[] mpH = new MediaPlayer[1];
        final VideoView[] vvH = new VideoView[1];

        if (item.isAudio) {
            TextView st = new TextView(this);
            st.setText("♪ Audio Preview chal raha hai...");
            st.setTextColor(Color.parseColor("#CE93D8"));
            st.setGravity(Gravity.CENTER);
            st.setPadding(0, dp(18), 0, dp(18));
            root.addView(st);
            try {
                MediaPlayer mp = new MediaPlayer();
                mpH[0] = mp;
                if (item.uri != null) mp.setDataSource(this, item.uri);
                else if (item.file != null) mp.setDataSource(item.file.getAbsolutePath());
                mp.setLooping(true);
                mp.prepare();
                mp.start();
            } catch (Throwable t) {
                st.setText("Audio preview play nahi ho paya");
            }
        } else {
            VideoView vv = new VideoView(this);
            vvH[0] = vv;
            FrameLayout box = new FrameLayout(this);
            box.setBackgroundColor(Color.BLACK);
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(260));
            flp.gravity = Gravity.CENTER;
            box.addView(vv, flp);
            root.addView(box, new LinearLayout.LayoutParams(dp(300), dp(260)));
            if (item.uri != null) vv.setVideoURI(item.uri);
            else if (item.file != null) vv.setVideoPath(item.file.getAbsolutePath());
            vv.setOnPreparedListener(mp -> { mp.setLooping(true); mp.start(); });
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, dp(12), 0, 0);

        Button useBtn = makeBtn("Is File Ko Edit Karo", "#1976D2");
        useBtn.setOnClickListener(v -> { dlg.dismiss(); openEntryForAction(item); });
        row.addView(useBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));

        Button clBtn = makeBtn("Band", "#37474F");
        clBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(86), dp(40));
        clp.setMargins(dp(8), 0, 0, 0);
        row.addView(clBtn, clp);
        root.addView(row, rlp);

        dlg.setOnDismissListener(d -> {
            if (mpH[0] != null) { try { mpH[0].stop(); mpH[0].release(); } catch (Throwable ignored) {} }
            if (vvH[0] != null) { try { vvH[0].stopPlayback(); } catch (Throwable ignored) {} }
        });
        dlg.setContentView(root);
        dlg.show();
    }

    private void openEntryForAction(final MediaEntry item) {
        if (item.uri != null) {
            copyUriAndHandle(item.uri, item.name);
        } else if (item.file != null && item.file.exists() && item.file.canRead()) {
            copyFileToWorkCache(item.file, item.name);
        } else {
            Toast.makeText(this, "File read nahi ho payi", Toast.LENGTH_SHORT).show();
        }
    }

    private void copyFileToWorkCache(final File src, final String dispName) {
        // Direct read if clean ASCII path & readable, else copy to cache so FFmpeg never fails on emojis/scoped storage
        if (src.canRead() && src.getAbsolutePath().matches("[a-zA-Z0-9_./\\- ]+")) {
            handleSelectedFile(src, dispName, false, 0L, -1L);
            return;
        }
        final AlertDialog dlg = showWorkingDialog("File taiyar ho rahi hai...");
        worker.execute(() -> {
            String ext = getExtWithDot(dispName, ".mp4");
            File tmp = new File(getCacheDir(), "mt_in_" + System.currentTimeMillis() + ext);
            boolean ok = false;
            try (InputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                ok = tmp.length() > 0;
            } catch (Throwable ignored) {}
            final boolean fOk = ok;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                if (fOk) handleSelectedFile(tmp, dispName, true, 0L, -1L);
                else handleSelectedFile(src, dispName, false, 0L, -1L);
            });
        });
    }

    private void copyUriAndHandle(final Uri uri, final String dispName) {
        final AlertDialog dlg = showWorkingDialog("File load ho rahi hai...");
        worker.execute(() -> {
            String ext = getExtWithDot(dispName, (MODE_TRIM.equals(mode) || MODE_FX.equals(mode) || MODE_VIZ.equals(mode)) && FILTER_AUDIO.equals(trimFilter) ? ".mp3" : ".mp4");
            File tmp = new File(getCacheDir(), "mt_in_" + System.currentTimeMillis() + ext);
            boolean ok = false;
            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(tmp)) {
                if (in != null) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    ok = tmp.length() > 0;
                }
            } catch (Throwable ignored) {}
            final boolean fOk = ok;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                if (fOk) handleSelectedFile(tmp, dispName, true, 0L, -1L);
                else Toast.makeText(this, "File read nahi ho payi", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private String getExtWithDot(String name, String defExt) {
        if (name == null) return defExt;
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) {
            String ext = name.substring(dot).toLowerCase(Locale.US).replaceAll("[^a-z0-9.]", "");
            if (ext.length() >= 2 && ext.length() <= 6) return ext;
        }
        return defExt;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_VIZ_BG && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri bgUri = data.getData();
            worker.execute(() -> {
                File tmpBg = new File(getCacheDir(), "mt_viz_bg_" + System.currentTimeMillis() + ".jpg");
                boolean ok = false;
                try (InputStream in = getContentResolver().openInputStream(bgUri);
                     FileOutputStream out = new FileOutputStream(tmpBg)) {
                    if (in != null) {
                        byte[] buf = new byte[32768];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        ok = tmpBg.length() > 256;
                    }
                } catch (Throwable ignored) {}
                final File fBg = ok ? tmpBg : null;
                mainHandler.post(() -> {
                    if (fBg != null && vizBgCallback != null) {
                        vizBgCallback.onReceiveValue(fBg);
                    } else {
                        Toast.makeText(this, "Photo load nahi ho payi", Toast.LENGTH_SHORT).show();
                    }
                });
            });
            return;
        }
        if (requestCode == REQ_PICK_MIX_AUDIO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri aUri = data.getData();
            String aName = "bgm_" + System.currentTimeMillis() + ".mp3";
            try (Cursor c = getContentResolver().query(aUri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) aName = c.getString(0);
            } catch (Throwable ignored) {}
            final String fName = aName;
            worker.execute(() -> {
                String ext = getExtWithDot(fName, ".mp3");
                File tmpAud = new File(getCacheDir(), "mt_mix_bgm_" + System.currentTimeMillis() + ext);
                boolean ok = false;
                try (InputStream in = getContentResolver().openInputStream(aUri);
                     FileOutputStream out = new FileOutputStream(tmpAud)) {
                    if (in != null) {
                        byte[] buf = new byte[32768];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        ok = tmpAud.length() > 512;
                    }
                } catch (Throwable ignored) {}
                final File fAud = ok ? tmpAud : null;
                mainHandler.post(() -> {
                    if (fAud != null && mixAudioCallback != null) {
                        mixAudioCallback.onReceiveValue(new Object[]{fAud, fName, Boolean.TRUE});
                    } else {
                        Toast.makeText(this, "Audio load nahi ho paya", Toast.LENGTH_SHORT).show();
                    }
                });
            });
            return;
        }
        if (requestCode == REQ_PICK_MEDIA && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            String dispName = "media_" + System.currentTimeMillis() + ((MODE_TRIM.equals(mode) || MODE_FX.equals(mode) || MODE_VIZ.equals(mode)) && FILTER_AUDIO.equals(trimFilter) ? ".mp3" : ".mp4");
            try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) dispName = c.getString(0);
            } catch (Throwable ignored) {}
            copyUriAndHandle(uri, dispName);
        }
    }

    private long getDurationMs(File f) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(f.getAbsolutePath());
            String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) return Math.max(1000L, Long.parseLong(d));
        } catch (Throwable ignored) {
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
        return 30000L;
    }

    private String fmtMs(long ms) {
        long sec = Math.max(0L, ms / 1000L);
        return String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L);
    }

    private static class ProSlimProgressBar extends View {
        private float fraction = -1f;
        private float shimmerPos = 0f;
        private final int trackCol;
        private final int fillCol;
        private final Paint pTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rTmp = new RectF();
        private final float d;

        ProSlimProgressBar(Context ctx) {
            super(ctx);
            d = ctx.getResources().getDisplayMetrics().density;
            boolean light = ThemeSyncManager.isLight(ctx);
            trackCol = light ? Color.parseColor("#DCE3EE") : Color.parseColor("#253045");
            fillCol = ThemeSyncManager.getAccentColor(ctx);
            pTrack.setColor(trackCol);
            pFill.setColor(fillCol);
        }

        void setFraction(float f) {
            fraction = Math.max(0f, Math.min(1f, f));
            invalidate();
        }

        void stepShimmer() {
            if (fraction >= 0f) return;
            shimmerPos += 0.045f;
            if (shimmerPos > 1.35f) shimmerPos = -0.35f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float barH = Math.min(h, 6.5f * d);
            float top = (h - barH) * 0.5f;
            float rad = barH * 0.5f;
            rTmp.set(0f, top, w, top + barH);
            c.drawRoundRect(rTmp, rad, rad, pTrack);
            if (fraction >= 0f) {
                float fw = Math.max(barH, w * fraction);
                rTmp.set(0f, top, Math.min(w, fw), top + barH);
                c.drawRoundRect(rTmp, rad, rad, pFill);
            } else {
                float segW = w * 0.34f;
                float l = Math.max(0f, (shimmerPos - 0.17f) * w);
                float r = Math.min(w, l + segW);
                if (r > l) {
                    rTmp.set(l, top, r, top + barH);
                    c.drawRoundRect(rTmp, rad, rad, pFill);
                }
            }
        }
    }

    private static class WorkProgressHandle {
        final AlertDialog dialog;
        final TextView pctTv;
        final TextView leftTv;
        final TextView rightTv;
        final ProSlimProgressBar bar;
        final long expectedDurMs;
        final long startedMs;

        WorkProgressHandle(AlertDialog d, TextView pct, TextView l, TextView r, ProSlimProgressBar b, long durMs) {
            dialog = d;
            pctTv = pct;
            leftTv = l;
            rightTv = r;
            bar = b;
            expectedDurMs = durMs;
            startedMs = android.os.SystemClock.uptimeMillis();
        }
    }

    private AlertDialog showWorkingDialog(String msg) {
        return showWorkingDialog(msg, 0L);
    }

    private AlertDialog showWorkingDialog(String msg, final long expectedDurMs) {
        final int bgCol = ThemeSyncManager.bgColor(this);
        final int borderCol = ThemeSyncManager.cardBorderColor(this);
        final int priCol = ThemeSyncManager.textPrimary(this);
        final int secCol = ThemeSyncManager.textSecondary(this);
        final int accCol = ThemeSyncManager.getAccentColor(this);
        final int accSoft = ThemeSyncManager.getAccentSoftBg(this);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgCol);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), borderCol);
        card.setBackground(bg);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = new TextView(this);
        titleTv.setText("Processing Studio...");
        titleTv.setTextColor(priCol);
        titleTv.setTextSize(16);
        titleTv.setTypeface(null, android.graphics.Typeface.BOLD);
        topRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView pctTv = new TextView(this);
        pctTv.setText(expectedDurMs > 0L ? "0%" : "LIVE");
        pctTv.setTextColor(accCol);
        pctTv.setTextSize(12);
        pctTv.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(accSoft);
        pbg.setCornerRadius(dp(10));
        pbg.setStroke(dp(1), accCol);
        pctTv.setBackground(pbg);
        pctTv.setPadding(dp(9), dp(3), dp(9), dp(3));
        topRow.addView(pctTv);
        card.addView(topRow);

        TextView msgTv = new TextView(this);
        msgTv.setText(msg);
        msgTv.setTextColor(secCol);
        msgTv.setTextSize(12.5f);
        msgTv.setPadding(0, dp(6), 0, dp(12));
        card.addView(msgTv);

        final ProSlimProgressBar bar = new ProSlimProgressBar(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
        blp.setMargins(0, 0, 0, dp(10));
        card.addView(bar, blp);

        LinearLayout statRow = new LinearLayout(this);
        statRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView leftTv = new TextView(this);
        leftTv.setText(expectedDurMs > 0L ? ("00:00 / " + fmtTimePro(expectedDurMs)) : "FFmpeg engine starting...");
        leftTv.setTextColor(priCol);
        leftTv.setTextSize(11.5f);
        leftTv.setTypeface(null, android.graphics.Typeface.BOLD);
        statRow.addView(leftTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView rightTv = new TextView(this);
        rightTv.setText("Speed: --");
        rightTv.setTextColor(accCol);
        rightTv.setTextSize(11.5f);
        rightTv.setTypeface(null, android.graphics.Typeface.BOLD);
        statRow.addView(rightTv);
        card.addView(statRow);

        final AlertDialog d = new AlertDialog.Builder(this)
            .setView(card)
            .setCancelable(false)
            .create();
        final WorkProgressHandle handle = new WorkProgressHandle(d, pctTv, leftTv, rightTv, bar, expectedDurMs);
        activeWorkHandle = handle;

        final Runnable[] shimRef = new Runnable[1];
        shimRef[0] = new Runnable() {
            @Override public void run() {
                if (!d.isShowing()) return;
                bar.stepShimmer();
                mainHandler.postDelayed(this, 45L);
            }
        };
        d.setOnDismissListener(di -> {
            mainHandler.removeCallbacks(shimRef[0]);
            if (activeWorkHandle == handle) activeWorkHandle = null;
        });
        d.show();
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int sw = getResources().getDisplayMetrics().widthPixels;
            d.getWindow().setLayout(Math.round(sw * 0.90f), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        mainHandler.post(shimRef[0]);
        return d;
    }

    private void dispatchFfmpegProgress(final long outMs, final String speedStr, final boolean done) {
        final WorkProgressHandle h = activeWorkHandle;
        if (h == null) return;
        mainHandler.post(() -> {
            try {
                if (!h.dialog.isShowing()) return;
                String spd = (speedStr != null && !speedStr.isEmpty() && !"N/A".equalsIgnoreCase(speedStr)) ? speedStr : "";
                if (h.expectedDurMs > 0L) {
                    float frac = done ? 1.0f : Math.max(0.01f, Math.min(0.99f, (float) outMs / (float) h.expectedDurMs));
                    int pct = Math.round(frac * 100f);
                    h.bar.setFraction(frac);
                    h.pctTv.setText(pct + "%");
                    h.leftTv.setText(fmtTimePro(Math.min(outMs, h.expectedDurMs)) + " / " + fmtTimePro(h.expectedDurMs));
                    String etaTxt = "";
                    if (!done && !spd.isEmpty()) {
                        try {
                            double spVal = Double.parseDouble(spd.replace("x", "").trim());
                            if (spVal > 0.05) {
                                long remSec = Math.max(1L, Math.round(((h.expectedDurMs - outMs) / 1000.0) / spVal));
                                etaTxt = " • ~" + remSec + "s";
                            }
                        } catch (Throwable ignored) {}
                    }
                    h.rightTv.setText(done ? "Finalizing..." : ("Speed: " + (spd.isEmpty() ? "--" : spd) + etaTxt));
                } else {
                    h.pctTv.setText(done ? "100%" : fmtTimePro(outMs));
                    if (done) h.bar.setFraction(1.0f);
                    h.leftTv.setText("Processed: " + fmtTimePro(outMs));
                    h.rightTv.setText("Speed: " + (spd.isEmpty() ? "--" : spd));
                }
            } catch (Throwable ignored) {}
        });
    }

    private String saveToPublicMyTube(File tempFile, String subFolder, String outName, String mime) {
        if (tempFile == null || !tempFile.exists() || tempFile.length() == 0) return null;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, outName);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MyTube/" + subFolder);
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    boolean wrote = false;
                    try (InputStream in = new FileInputStream(tempFile);
                         OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out != null) {
                            byte[] buf = new byte[32768];
                            int n;
                            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                            wrote = true;
                        }
                    } catch (Throwable wErr) {
                        try { getContentResolver().delete(uri, null, null); } catch (Throwable ignored2) {}
                        throw wErr;
                    }
                    if (!wrote) {
                        try { getContentResolver().delete(uri, null, null); } catch (Throwable ignored2) {}
                    } else {
                        ContentValues done = new ContentValues();
                        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                        getContentResolver().update(uri, done, null, null);
                        try { MediaDeleteHelper.bumpChangeVersion(); } catch (Throwable ignored) {}
                        return "Download/MyTube/" + subFolder + "/" + outName;
                    }
                }
            } catch (Throwable ignored) {}
        }
        try {
            File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube/" + subFolder);
            if (!outDir.exists()) outDir.mkdirs();
            File dst = new File(outDir, outName);
            int k = 1;
            while (dst.exists()) {
                int dot = outName.lastIndexOf('.');
                String st = dot > 0 ? outName.substring(0, dot) : outName;
                String ex = dot > 0 ? outName.substring(dot) : "";
                dst = new File(outDir, st + "_" + k + ex);
                k++;
            }
            try (InputStream in = new FileInputStream(tempFile); FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            MediaScannerConnection.scanFile(this, new String[]{dst.getAbsolutePath()}, new String[]{mime}, null);
            try { MediaDeleteHelper.bumpChangeVersion(); } catch (Throwable ignored) {}
            return "Download/MyTube/" + subFolder + "/" + dst.getName();
        } catch (Throwable t) {
            return null;
        }
    }

    private boolean runFfmpeg(List<String> args) {
        resolveFfmpegFallback();
        if (ffmpegBin == null || ffmpegBin.isEmpty() || !new File(ffmpegBin).exists()) {
            lastFfmpegErr = "FFmpeg binary nahi mili";
            return false;
        }
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add(ffmpegBin);
            cmd.add("-y");
            cmd.add("-nostdin");
            cmd.add("-loglevel");
            cmd.add("error");
            cmd.add("-progress");
            cmd.add("pipe:1");
            cmd.add("-nostats");
            cmd.addAll(args);

            ProcessBuilder pb = new ProcessBuilder(cmd);
            if (libDir != null && !libDir.isEmpty()) {
                String old = pb.environment().get("LD_LIBRARY_PATH");
                pb.environment().put("LD_LIBRARY_PATH", old == null || old.isEmpty() ? libDir : (libDir + ":" + old));
            }
            pb.redirectErrorStream(true);
            Process p = pb.start();
            StringBuilder errSb = new StringBuilder();
            long curOutMs = 0L;
            String curSpeed = "";
            long lastUiPush = 0L;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String tr = line.trim();
                    if (tr.isEmpty()) continue;
                    if (tr.startsWith("out_time_us=") || tr.startsWith("out_time_ms=")) {
                        try {
                            long us = Long.parseLong(tr.substring(tr.indexOf('=') + 1).trim());
                            if (us > 0L) curOutMs = us / 1000L;
                        } catch (Throwable ignored) {}
                    } else if (tr.startsWith("speed=")) {
                        curSpeed = tr.substring(6).trim();
                    } else if (tr.startsWith("progress=")) {
                        boolean isEnd = tr.endsWith("end");
                        long now = android.os.SystemClock.uptimeMillis();
                        if (isEnd || (now - lastUiPush) >= 160L) {
                            lastUiPush = now;
                            dispatchFfmpegProgress(curOutMs, curSpeed, isEnd);
                        }
                    } else if (tr.startsWith("frame=") || tr.startsWith("fps=") || tr.startsWith("stream_")
                        || tr.startsWith("bitrate=") || tr.startsWith("total_size=") || tr.startsWith("out_time=")
                        || tr.startsWith("dup_frames=") || tr.startsWith("drop_frames=")) {
                        // Normal FFmpeg progress telemetry key; skip from error buffer
                    } else {
                        if (errSb.length() < 320) errSb.append(tr).append(" ");
                    }
                }
            }
            int rc = p.waitFor();
            if (rc != 0) lastFfmpegErr = errSb.toString().trim();
            return rc == 0;
        } catch (Throwable t) {
            lastFfmpegErr = String.valueOf(t.getMessage());
            return false;
        }
    }

    private boolean muxNativeRange(File src, File dst, long startMs, long endMs, boolean audioOnly) {
        MediaExtractor ex = new MediaExtractor();
        MediaMuxer mux = null;
        try {
            ex.setDataSource(src.getAbsolutePath());
            int trackCount = ex.getTrackCount();
            List<Integer> srcTracks = new ArrayList<>();
            List<Integer> dstTracks = new ArrayList<>();
            mux = new MediaMuxer(dst.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            for (int i = 0; i < trackCount; i++) {
                MediaFormat fmt = ex.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                boolean want = audioOnly ? mime.startsWith("audio/") : (mime.startsWith("video/") || mime.startsWith("audio/"));
                if (want) {
                    try {
                        int dt = mux.addTrack(fmt);
                        srcTracks.add(i);
                        dstTracks.add(dt);
                    } catch (Throwable ignored) {}
                }
            }
            if (srcTracks.isEmpty()) return false;
            mux.start();

            long startUs = Math.max(0L, startMs * 1000L);
            long endUs = endMs > 0 ? endMs * 1000L : Long.MAX_VALUE;
            ByteBuffer buf = ByteBuffer.allocate(1024 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

            for (int idx = 0; idx < srcTracks.size(); idx++) {
                int st = srcTracks.get(idx);
                int dt = dstTracks.get(idx);
                ex.selectTrack(st);
                ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                long firstTs = -1L;
                while (true) {
                    info.offset = 0;
                    info.size = ex.readSampleData(buf, 0);
                    if (info.size < 0) break;
                    long ts = ex.getSampleTime();
                    if (ts > endUs) break;
                    if (ts >= startUs || firstTs >= 0L) {
                        if (firstTs < 0L) firstTs = ts;
                        info.presentationTimeUs = Math.max(0L, ts - firstTs);
                        info.flags = (ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                        mux.writeSampleData(dt, buf, info);
                    }
                    if (!ex.advance()) break;
                }
                ex.unselectTrack(st);
            }
            mux.stop();
            return dst.exists() && dst.length() > 1024;
        } catch (Throwable t) {
            try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
            return false;
        } finally {
            try { if (mux != null) mux.release(); } catch (Throwable ignored) {}
            try { ex.release(); } catch (Throwable ignored) {}
        }
    }

    private void handleSelectedFile(final File srcFile, final String dispName, final boolean deleteSrcAfter, long savedStartMs, long savedEndMs) {
        try {
            if (activeEditDialog != null && activeEditDialog.isShowing()) activeEditDialog.dismiss();
        } catch (Throwable ignored) {}

        if (MODE_STATUS.equals(mode)) {
            showVideoActionWithPreview(srcFile, dispName, deleteSrcAfter, true);
        } else if (MODE_MP3.equals(mode)) {
            showVideoActionWithPreview(srcFile, dispName, deleteSrcAfter, false);
        } else if (MODE_FX.equals(mode)) {
            showProAudioFxDialog(srcFile, dispName, deleteSrcAfter);
        } else if (MODE_VIZ.equals(mode)) {
            showVisualizerStudioDialog(srcFile, dispName, deleteSrcAfter);
        } else if (MODE_MIX.equals(mode)) {
            showVideoAudioMixerDialog(srcFile, dispName, deleteSrcAfter);
        } else {
            showVisualTrimDialog(srcFile, dispName, deleteSrcAfter, savedStartMs, savedEndMs);
        }
    }

private String fmtTimePro(long ms) {
    if (ms < 0L) ms = 0L;
    long totalSec = ms / 1000L;
    long h = totalSec / 3600L;
    long m = (totalSec % 3600L) / 60L;
    long s = totalSec % 60L;
    if (h > 0L) {
        return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
    }
    return String.format(Locale.US, "%02d:%02d", m, s);
}

private String fmtTimeDec(long ms) {
    if (ms < 0L) ms = 0L;
    long totalSec = ms / 1000L;
    long tenths = (ms % 1000L) / 100L;
    long h = totalSec / 3600L;
    long m = (totalSec % 3600L) / 60L;
    long s = totalSec % 60L;
    if (h > 0L) {
        return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
    }
    return String.format(Locale.US, "%02d:%02d.%d", m, s, tenths);
}

private static void safeSeekPlayer(MediaPlayer mp, VideoView vv, long targetMs) {
    long ms = Math.max(0L, targetMs);
    try {
        if (mp != null) {
            if (Build.VERSION.SDK_INT >= 26) {
                mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST);
            } else {
                mp.seekTo((int) ms);
            }
            return;
        }
    } catch (Throwable ignored) {}
    try {
        if (vv != null) vv.seekTo((int) ms);
    } catch (Throwable ignored) {}
}

    private static class ProStudioTimelineView extends View {
        interface Listener {
            void onRangeChanged(long startMs, long endMs, boolean isStartThumb, boolean fromUser);
            void onScrubPlayhead(long posMs, boolean isFinal);
        }

        private long durationMs = 60000L;
        private long startMs = 0L;
        private long endMs = 60000L;
        private long playheadMs = 0L;
        private boolean isAudioMode = false;
        private boolean lightTheme = false;
        private int accentCol = Color.parseColor("#F97316");
        private int surfaceCol = Color.parseColor("#182030");
        private List<Bitmap> filmFrames = new ArrayList<>();
        private float[] waveBars = new float[56];
        private Listener listener;
        private int activeDrag = 0;

        private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pDim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pHandle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pGrip = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pWaveIn = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pWaveOut = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pPlay = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pPlayRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pBubble = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pBubbleTx = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rTmp = new RectF();
        private final float d;

        ProStudioTimelineView(Context ctx) {
            super(ctx);
            d = ctx.getResources().getDisplayMetrics().density;
            refreshTheme(ctx);
            generateWavePattern(1337L);
        }

        boolean isUserDragging() { return activeDrag != 0; }
        long getPlayheadMs() { return playheadMs; }

        void refreshTheme(Context ctx) {
            lightTheme = ThemeSyncManager.isLight(ctx);
            accentCol = ThemeSyncManager.getAccentColor(ctx);
            surfaceCol = lightTheme ? Color.parseColor("#E8EDF5") : Color.parseColor("#161D2B");

            pBg.setColor(surfaceCol);
            pDim.setColor(lightTheme ? Color.argb(145, 241, 245, 249) : Color.argb(175, 10, 14, 22));
            pBorder.setColor(accentCol);
            pBorder.setStyle(Paint.Style.STROKE);
            pBorder.setStrokeWidth(2.6f * d);
            pHandle.setColor(accentCol);
            pGrip.setColor(Color.WHITE);
            pGrip.setStrokeWidth(1.8f * d);
            pGrip.setStrokeCap(Paint.Cap.ROUND);
            pWaveIn.setColor(accentCol);
            pWaveOut.setColor(lightTheme ? Color.parseColor("#94A3B8") : Color.parseColor("#475569"));
            pPlay.setColor(lightTheme ? Color.parseColor("#0F172A") : Color.WHITE);
            pPlay.setStrokeWidth(2.8f * d);
            pPlayRing.setColor(lightTheme ? Color.WHITE : Color.parseColor("#0F172A"));
            pPlayRing.setStyle(Paint.Style.STROKE);
            pPlayRing.setStrokeWidth(2.0f * d);
            pBubble.setColor(lightTheme ? Color.parseColor("#0F172A") : Color.parseColor("#F8FAFC"));
            pBubbleTx.setColor(lightTheme ? Color.WHITE : Color.parseColor("#0F172A"));
            pBubbleTx.setTextSize(10.5f * d);
            pBubbleTx.setFakeBoldText(true);
            pBubbleTx.setTextAlign(Paint.Align.CENTER);
            invalidate();
        }

        void generateWavePattern(long seed) {
            long x = seed ^ 0x5DEECE66DL;
            for (int i = 0; i < waveBars.length; i++) {
                x = (x * 1103515245L + 12345L) & 0x7fffffffL;
                float base = 0.22f + ((x % 1000) / 1000f) * 0.72f;
                float env = (float) Math.sin((i + 1) * Math.PI / (waveBars.length + 1));
                waveBars[i] = Math.max(0.16f, Math.min(0.95f, base * (0.55f + 0.45f * env)));
            }
            invalidate();
        }

        void setAudioMode(boolean aud) { isAudioMode = aud; invalidate(); }
        void setFilmFrames(List<Bitmap> frames) { filmFrames = frames != null ? frames : new ArrayList<>(); invalidate(); }

        void setData(long durMs, long sMs, long eMs, Listener l) {
            durationMs = Math.max(1000L, durMs);
            startMs = Math.max(0L, Math.min(sMs, durationMs - 1000L));
            endMs = Math.max(startMs + 1000L, Math.min(eMs, durationMs));
            playheadMs = startMs;
            listener = l;
            invalidate();
        }

        void setRange(long sMs, long eMs) {
            startMs = Math.max(0L, Math.min(sMs, durationMs - 1000L));
            endMs = Math.max(startMs + 1000L, Math.min(eMs, durationMs));
            if (playheadMs < startMs || playheadMs > endMs) playheadMs = startMs;
            invalidate();
        }

        void setPlayhead(long ms) {
            if (activeDrag == 3) return;
            playheadMs = Math.max(startMs, Math.min(endMs, ms));
            invalidate();
        }

        void forcePlayhead(long ms) {
            playheadMs = Math.max(startMs, Math.min(endMs, ms));
            invalidate();
        }

        private float trackLeft() { return 18f * d; }
        private float trackRight() { return Math.max(trackLeft() + 10f * d, getWidth() - 18f * d); }
        private float trackTop() { return 26f * d; }
        private float trackBottom() { return getHeight() - 10f * d; }

        private float msToX(long ms) {
            float l = trackLeft();
            float w = trackRight() - l;
            return l + w * ((float) ms / (float) Math.max(1L, durationMs));
        }

        private long xToMs(float x) {
            float l = trackLeft();
            float r = trackRight();
            float f = Math.max(0f, Math.min(1f, (x - l) / Math.max(1f, r - l)));
            return (long) (f * durationMs);
        }

        private String fmtBubble(long ms) {
            long sec = Math.max(0L, ms / 1000L);
            long h = sec / 3600L;
            long m = (sec % 3600L) / 60L;
            long s = sec % 60L;
            return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s)
                         : String.format(Locale.US, "%02d:%02d", m, s);
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float tl = trackLeft(), tr = trackRight(), tt = trackTop(), tb = trackBottom();
            float tw = tr - tl, th = tb - tt, rad = 9f * d;
            rTmp.set(tl, tt, tr, tb);
            c.drawRoundRect(rTmp, rad, rad, pBg);

            float sx = msToX(startMs), ex = msToX(endMs), px = msToX(playheadMs);

            if (!isAudioMode && !filmFrames.isEmpty()) {
                int n = filmFrames.size();
                float cellW = tw / n;
                int save = c.save();
                android.graphics.Path clip = new android.graphics.Path();
                clip.addRoundRect(rTmp, rad, rad, android.graphics.Path.Direction.CW);
                c.clipPath(clip);
                for (int i = 0; i < n; i++) {
                    Bitmap bm = filmFrames.get(i);
                    if (bm != null && !bm.isRecycled()) {
                        rTmp.set(tl + i * cellW, tt, tl + (i + 1) * cellW + 1f, tb);
                        c.drawBitmap(bm, null, rTmp, null);
                    }
                }
                c.restoreToCount(save);
            } else {
                int n = waveBars.length;
                float step = tw / n;
                float barW = Math.max(2f * d, step * 0.56f);
                float midY = (tt + tb) * 0.5f;
                for (int i = 0; i < n; i++) {
                    float bx = tl + i * step + (step - barW) * 0.5f;
                    float bh = waveBars[i] * (th * 0.78f);
                    float cx = bx + barW * 0.5f;
                    rTmp.set(bx, midY - bh * 0.5f, bx + barW, midY + bh * 0.5f);
                    c.drawRoundRect(rTmp, barW * 0.5f, barW * 0.5f, (cx >= sx && cx <= ex) ? pWaveIn : pWaveOut);
                }
            }

            if (sx > tl) { rTmp.set(tl, tt, sx, tb); c.drawRect(rTmp, pDim); }
            if (ex < tr) { rTmp.set(ex, tt, tr, tb); c.drawRect(rTmp, pDim); }

            rTmp.set(sx, tt + 1.2f * d, ex, tb - 1.2f * d);
            c.drawRect(rTmp, pBorder);

            float hw = 14f * d, midY = (tt + tb) * 0.5f;
            rTmp.set(sx - hw * 0.5f, tt - 2f * d, sx + hw * 0.5f, tb + 2f * d);
            c.drawRoundRect(rTmp, 6f * d, 6f * d, pHandle);
            c.drawLine(sx - 1.8f * d, midY - 9f * d, sx - 1.8f * d, midY + 9f * d, pGrip);
            c.drawLine(sx + 1.8f * d, midY - 9f * d, sx + 1.8f * d, midY + 9f * d, pGrip);

            rTmp.set(ex - hw * 0.5f, tt - 2f * d, ex + hw * 0.5f, tb + 2f * d);
            c.drawRoundRect(rTmp, 6f * d, 6f * d, pHandle);
            c.drawLine(ex - 1.8f * d, midY - 9f * d, ex - 1.8f * d, midY + 9f * d, pGrip);
            c.drawLine(ex + 1.8f * d, midY - 9f * d, ex + 1.8f * d, midY + 9f * d, pGrip);

            if (px >= sx - 2f * d && px <= ex + 2f * d) {
                float cpx = Math.max(sx, Math.min(ex, px));
                c.drawLine(cpx, tt - 4f * d, cpx, tb + 4f * d, pPlay);
                float knobR = (activeDrag == 3) ? (7.5f * d) : (5.8f * d);
                c.drawCircle(cpx, tt - 4f * d, knobR, pPlay);
                c.drawCircle(cpx, tt - 4f * d, knobR, pPlayRing);
                c.drawCircle(cpx, tb + 4f * d, 3.6f * d, pPlay);
            }

            if (activeDrag != 0) {
                long bMs = activeDrag == 1 ? startMs : (activeDrag == 2 ? endMs : playheadMs);
                float bx = activeDrag == 1 ? sx : (activeDrag == 2 ? ex : px);
                String bTxt = fmtBubble(bMs);
                float bw = Math.max(46f * d, pBubbleTx.measureText(bTxt) + 14f * d);
                bx = Math.max(bw * 0.5f + 2f * d, Math.min(getWidth() - bw * 0.5f - 2f * d, bx));
                rTmp.set(bx - bw * 0.5f, 1f * d, bx + bw * 0.5f, 18.5f * d);
                c.drawRoundRect(rTmp, 6f * d, 6f * d, pBubble);
                c.drawText(bTxt, bx, 13.2f * d, pBubbleTx);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float x = ev.getX(), y = ev.getY();
            float sx = msToX(startMs), ex = msToX(endMs), px = msToX(playheadMs);
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float ds = Math.abs(x - sx), de = Math.abs(x - ex), dpDist = Math.abs(x - px);
                boolean nearTopKnob = (y <= trackTop() + 8f * d) && dpDist <= 24f * d;
                if (nearTopKnob || (dpDist <= 18f * d && dpDist < ds && dpDist < de)) activeDrag = 3;
                else if (ds <= 20f * d || de <= 20f * d) activeDrag = (ds <= de) ? 1 : 2;
                else if (x > sx && x < ex) activeDrag = 3;
                else activeDrag = (ds <= de) ? 1 : 2;
                handleDrag(x, false);
                return true;
            } else if (ev.getAction() == MotionEvent.ACTION_MOVE) {
                if (activeDrag != 0) handleDrag(x, false);
                return true;
            } else if (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                if (activeDrag == 3 && listener != null) listener.onScrubPlayhead(playheadMs, true);
                activeDrag = 0;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                return true;
            }
            return super.onTouchEvent(ev);
        }

        private void handleDrag(float x, boolean isFinal) {
            long t = xToMs(x);
            if (activeDrag == 1) {
                startMs = Math.max(0L, Math.min(t, endMs - 1000L));
                if (playheadMs < startMs) playheadMs = startMs;
                invalidate();
                if (listener != null) listener.onRangeChanged(startMs, endMs, true, true);
            } else if (activeDrag == 2) {
                endMs = Math.min(durationMs, Math.max(t, startMs + 1000L));
                if (playheadMs > endMs) playheadMs = endMs;
                invalidate();
                if (listener != null) listener.onRangeChanged(startMs, endMs, false, true);
            } else if (activeDrag == 3) {
                playheadMs = Math.max(startMs, Math.min(endMs, t));
                invalidate();
                if (listener != null) listener.onScrubPlayhead(playheadMs, isFinal);
            }
        }
    }

private void showVideoActionWithPreview(final File srcFile, final String dispName, final boolean delAfter, final boolean isStatusMode) {
    saveActiveEditSession(isStatusMode ? MODE_STATUS : MODE_MP3, srcFile, dispName, delAfter, 0L, 0L);
    long durMs = getDurationMs(srcFile);
    int parts = Math.max(1, (int) Math.ceil(durMs / 30000.0));

    boolean light = ThemeSyncManager.isLight(this);
    int bgCol = ThemeSyncManager.bgColor(this);
    int borderCol = ThemeSyncManager.cardBorderColor(this);
    int priCol = ThemeSyncManager.textPrimary(this);
    int secCol = ThemeSyncManager.textSecondary(this);
    int accCol = ThemeSyncManager.getAccentColor(this);

    final Dialog dlg = new Dialog(this);
    dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
    dlg.setCancelable(false);

    ScrollView scroll = new ScrollView(this);
    GradientDrawable dlgBg = new GradientDrawable();
    dlgBg.setColor(bgCol);
    dlgBg.setCornerRadius(dp(18));
    dlgBg.setStroke(dp(1), borderCol);
    scroll.setBackground(dlgBg);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(16), dp(16), dp(16), dp(16));
    scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    TextView title = new TextView(this);
    title.setText(isStatusMode ? "WhatsApp 30s Status / Video Studio" : "Video → MP3 Audio Converter");
    title.setTextColor(priCol);
    title.setTextSize(17);
    title.setTypeface(null, android.graphics.Typeface.BOLD);
    root.addView(title);

    TextView info = new TextView(this);
    info.setText(dispName + "\nDuration: " + fmtTimePro(durMs) + (isStatusMode ? ("  •  ~" + parts + " Status parts") : ""));
    info.setTextColor(secCol);
    info.setTextSize(12);
    info.setMaxLines(3);
    info.setEllipsize(TextUtils.TruncateAt.END);
    info.setPadding(0, dp(4), 0, dp(10));
    root.addView(info);

    final VideoView vv = new VideoView(this);
    FrameLayout vBox = new FrameLayout(this);
    GradientDrawable vBg = new GradientDrawable();
    vBg.setColor(Color.BLACK);
    vBg.setCornerRadius(dp(12));
    vBox.setBackground(vBg);
    vBox.setClipToOutline(true);
    FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    vlp.gravity = Gravity.CENTER;
    vBox.addView(vv, vlp);
    root.addView(vBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)));
    vv.setVideoPath(srcFile.getAbsolutePath());
    vv.setOnPreparedListener(mp -> { mp.setLooping(true); mp.start(); });

    if (isStatusMode) {
        Button customTrimBtn = makeBtn("✂ Custom Trim Video (Apni Marzi Se Kaatein)", String.format("#%06X", (0xFFFFFF & accCol)));
        customTrimBtn.setOnClickListener(v -> {
            dlg.dismiss();
            showVisualTrimDialog(srcFile, dispName, delAfter, 0L, durMs);
        });
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        ctlp.setMargins(0, dp(12), 0, dp(8));
        root.addView(customTrimBtn, ctlp);

        Button goBtn = makeBtn("Auto 30s Status Clips Banao (" + parts + " Parts)", "#1976D2");
        goBtn.setOnClickListener(v -> {
            dlg.dismiss();
            clearActiveEditSession(false);
            runStatusCut(srcFile, dispName, delAfter);
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        glp.setMargins(0, 0, 0, dp(6));
        root.addView(goBtn, glp);
    } else {
        String[] labels = new String[]{"320k High Quality MP3", "192k Standard MP3", "128k Light MP3"};
        final String[] vals = new String[]{"320k", "192k", "128k"};
        for (int i = 0; i < labels.length; i++) {
            final String br = vals[i];
            Button b = makeBtn(labels[i], i == 0 ? "#2E7D32" : (light ? "#334155" : "#1E3A2F"));
            b.setOnClickListener(v -> {
                dlg.dismiss();
                clearActiveEditSession(false);
                runVideoToMp3(srcFile, dispName, br, delAfter);
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
            blp.setMargins(0, dp(i == 0 ? 12 : 6), 0, 0);
            root.addView(b, blp);
        }
    }

    Button cancelBtn = makeBtn("Band Karo", light ? "#475569" : "#37474F");
    cancelBtn.setOnClickListener(v -> { dlg.dismiss(); clearActiveEditSession(true); });
    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
    clp.setMargins(0, dp(8), 0, 0);
    root.addView(cancelBtn, clp);

    dlg.setOnDismissListener(d -> { try { vv.stopPlayback(); } catch (Throwable ignored) {} });
    dlg.setContentView(scroll);
    if (dlg.getWindow() != null) {
        dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        int screenW = getResources().getDisplayMetrics().widthPixels;
        dlg.getWindow().setLayout(Math.round(screenW * 0.94f), ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    activeEditDialog = dlg;
    dlg.show();
}

// Unified Pro Studio Trimmer (Identical Studio-Grade UI for BOTH Video & Audio)
private void showVisualTrimDialog(final File src, final String dispName, final boolean delAfter, long savedStartMs, long savedEndMs) {
    final long durMs = getDurationMs(src);
    long initStart = (savedStartMs >= 0L && savedStartMs < durMs - 1000L) ? savedStartMs : 0L;
    long initEnd = (savedEndMs > initStart + 900L && savedEndMs <= durMs) ? savedEndMs : durMs;
    if (initEnd <= initStart) initEnd = durMs;

    final long[] range = new long[]{initStart, initEnd};
    final boolean[] exactMode = new boolean[]{false};
    final boolean[] loopMode = new boolean[]{true};
    saveActiveEditSession(MODE_TRIM, src, dispName, delAfter, range[0], range[1]);

    String low = dispName.toLowerCase(Locale.US);
    final boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav") || low.endsWith(".aac")
        || low.endsWith(".ogg") || low.endsWith(".opus") || low.endsWith(".flac") || low.endsWith(".amr");
    if (isAud) exactMode[0] = true;

    final boolean light = ThemeSyncManager.isLight(this);
    final int bgCol = ThemeSyncManager.bgColor(this);
    final int cardCol = ThemeSyncManager.cardColor(this);
    final int borderCol = ThemeSyncManager.cardBorderColor(this);
    final int priCol = ThemeSyncManager.textPrimary(this);
    final int secCol = ThemeSyncManager.textSecondary(this);
    final int accCol = ThemeSyncManager.getAccentColor(this);
    final int accSoft = ThemeSyncManager.getAccentSoftBg(this);
    final String accHex = String.format("#%06X", (0xFFFFFF & accCol));

    final Dialog dlg = new Dialog(this);
    dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
    dlg.setCancelable(false);

    ScrollView scroll = new ScrollView(this);
    GradientDrawable sheetBg = new GradientDrawable();
    sheetBg.setColor(bgCol);
    sheetBg.setCornerRadius(dp(20));
    sheetBg.setStroke(dp(1), borderCol);
    scroll.setBackground(sheetBg);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(14), dp(14), dp(14), dp(14));
    scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    LinearLayout headRow = new LinearLayout(this);
    headRow.setOrientation(LinearLayout.HORIZONTAL);
    headRow.setGravity(Gravity.CENTER_VERTICAL);

    TextView badge = new TextView(this);
    badge.setText(isAud ? "AUDIO STUDIO" : "VIDEO STUDIO");
    badge.setTextColor(accCol);
    badge.setTextSize(10);
    badge.setTypeface(null, android.graphics.Typeface.BOLD);
    GradientDrawable bBg = new GradientDrawable();
    bBg.setColor(accSoft);
    bBg.setCornerRadius(dp(6));
    bBg.setStroke(dp(1), accCol);
    badge.setBackground(bBg);
    badge.setPadding(dp(7), dp(3), dp(7), dp(3));
    headRow.addView(badge);

    TextView title = new TextView(this);
    title.setText("  Pro Trimmer");
    title.setTextColor(priCol);
    title.setTextSize(16);
    title.setTypeface(null, android.graphics.Typeface.BOLD);
    headRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    TextView totBadge = new TextView(this);
    totBadge.setText("Total " + fmtTimePro(durMs));
    totBadge.setTextColor(secCol);
    totBadge.setTextSize(11);
    totBadge.setTypeface(null, android.graphics.Typeface.BOLD);
    headRow.addView(totBadge);
    root.addView(headRow);

    TextView nameTv = new TextView(this);
    nameTv.setText(dispName);
    nameTv.setTextColor(secCol);
    nameTv.setTextSize(12);
    nameTv.setMaxLines(1);
    nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    nameTv.setPadding(0, dp(4), 0, dp(10));
    root.addView(nameTv);

    final VideoView[] vvH = new VideoView[1];
    final MediaPlayer[] mpH = new MediaPlayer[1];
    final boolean[] playing = new boolean[]{false};
    final TextView liveTimeBadge = new TextView(this);
    final TextView audioSubTv = new TextView(this);

    FrameLayout stageBox = new FrameLayout(this);
    GradientDrawable stBg = new GradientDrawable();
    stBg.setColor(isAud ? (light ? Color.parseColor("#141926") : Color.parseColor("#0D121D")) : Color.BLACK);
    stBg.setCornerRadius(dp(14));
    stBg.setStroke(dp(1), borderCol);
    stageBox.setBackground(stBg);
    stageBox.setClipToOutline(true);

    if (isAud) {
        LinearLayout audStage = new LinearLayout(this);
        audStage.setOrientation(LinearLayout.HORIZONTAL);
        audStage.setGravity(Gravity.CENTER_VERTICAL);
        audStage.setPadding(dp(14), dp(14), dp(14), dp(14));

        final ImageView artIv = new ImageView(this);
        artIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable artBg = new GradientDrawable();
        artBg.setColor(Color.parseColor("#241B38"));
        artBg.setCornerRadius(dp(12));
        artIv.setBackground(artBg);
        artIv.setClipToOutline(true);

        FrameLayout artWrap = new FrameLayout(this);
        final TextView noteIcon = new TextView(this);
        noteIcon.setText("♪");
        noteIcon.setTextColor(accCol);
        noteIcon.setTextSize(28);
        noteIcon.setGravity(Gravity.CENTER);
        artWrap.addView(artIv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        artWrap.addView(noteIcon, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams awlp = new LinearLayout.LayoutParams(dp(74), dp(74));
        awlp.setMargins(0, 0, dp(12), 0);
        audStage.addView(artWrap, awlp);

        LinearLayout audMeta = new LinearLayout(this);
        audMeta.setOrientation(LinearLayout.VERTICAL);
        TextView audHead = new TextView(this);
        audHead.setText("Audio Preview Ready");
        audHead.setTextColor(Color.WHITE);
        audHead.setTextSize(14);
        audHead.setTypeface(null, android.graphics.Typeface.BOLD);
        audMeta.addView(audHead);

        audioSubTv.setText("Timeline par Start / End drag karein ya beech mein tap karke sunein");
        audioSubTv.setTextColor(Color.parseColor("#B0BEC5"));
        audioSubTv.setTextSize(11.5f);
        audioSubTv.setPadding(0, dp(4), 0, 0);
        audMeta.addView(audioSubTv);

        audStage.addView(audMeta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stageBox.addView(audStage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stageBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(112)));

        thumbPool.execute(() -> {
            Bitmap art = null;
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(src.getAbsolutePath());
                byte[] raw = mmr.getEmbeddedPicture();
                if (raw != null && raw.length > 0) art = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            } catch (Throwable ignored) {
            } finally {
                try { mmr.release(); } catch (Throwable ignored) {}
            }
            if (art != null) {
                final Bitmap fArt = art;
                mainHandler.post(() -> {
                    if (dlg.isShowing()) {
                        artIv.setImageBitmap(fArt);
                        noteIcon.setText("");
                    }
                });
            }
        });

        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(src.getAbsolutePath());
            mp.prepare();
            safeSeekPlayer(mp, null, range[0]);
            mpH[0] = mp;
        } catch (Throwable ignored) {}
    } else {
        VideoView vv = new VideoView(this);
        vvH[0] = vv;
        FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        vlp.gravity = Gravity.CENTER;
        stageBox.addView(vv, vlp);
        root.addView(stageBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)));
        vv.setVideoPath(src.getAbsolutePath());
        vv.setOnPreparedListener(mp -> {
            mpH[0] = mp;
            safeSeekPlayer(mp, vv, range[0]);
            try {
                mp.start();
                mainHandler.postDelayed(() -> {
                    try {
                        if (!playing[0] && mp.isPlaying()) {
                            mp.pause();
                            safeSeekPlayer(mp, vv, range[0]);
                        }
                    } catch (Throwable ignored) {}
                }, 90L);
            } catch (Throwable ignored) {}
        });
    }

    liveTimeBadge.setText(fmtTimePro(range[0]) + " / " + fmtTimePro(range[1]));
    liveTimeBadge.setTextColor(Color.WHITE);
    liveTimeBadge.setTextSize(10.5f);
    liveTimeBadge.setTypeface(null, android.graphics.Typeface.BOLD);
    GradientDrawable ltBg = new GradientDrawable();
    ltBg.setColor(Color.argb(185, 10, 14, 22));
    ltBg.setCornerRadius(dp(6));
    liveTimeBadge.setBackground(ltBg);
    liveTimeBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
    FrameLayout.LayoutParams ltlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    ltlp.gravity = Gravity.BOTTOM | Gravity.END;
    ltlp.setMargins(0, 0, dp(8), dp(8));
    stageBox.addView(liveTimeBadge, ltlp);

    LinearLayout statRow = new LinearLayout(this);
    statRow.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    srlp.setMargins(0, dp(10), 0, dp(4));

    final TextView[] statVals = new TextView[3];
    String[] statTitles = new String[]{"START", "SELECTED CUT", "END"};
    for (int i = 0; i < 3; i++) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(6), dp(7), dp(6), dp(7));
        GradientDrawable pBg = new GradientDrawable();
        pBg.setColor(i == 1 ? accSoft : cardCol);
        pBg.setCornerRadius(dp(10));
        pBg.setStroke(dp(1), i == 1 ? accCol : borderCol);
        pill.setBackground(pBg);

        TextView kTv = new TextView(this);
        kTv.setText(statTitles[i]);
        kTv.setTextColor(i == 1 ? accCol : secCol);
        kTv.setTextSize(9.5f);
        kTv.setTypeface(null, android.graphics.Typeface.BOLD);
        pill.addView(kTv);

        TextView vTv = new TextView(this);
        vTv.setTextColor(i == 1 ? accCol : priCol);
        vTv.setTextSize(13.5f);
        vTv.setTypeface(null, android.graphics.Typeface.BOLD);
        vTv.setPadding(0, dp(1), 0, 0);
        pill.addView(vTv);
        statVals[i] = vTv;

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (i > 0) plp.setMargins(dp(6), 0, 0, 0);
        statRow.addView(pill, plp);
    }
    root.addView(statRow, srlp);

    final ProStudioTimelineView cutter = new ProStudioTimelineView(this);
    cutter.setAudioMode(isAud);
    cutter.generateWavePattern(dispName.hashCode() ^ durMs);
    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(80));
    clp.setMargins(0, dp(2), 0, dp(6));
    root.addView(cutter, clp);

    final List<Bitmap> extractedFrames = new ArrayList<>();
    if (!isAud) {
        thumbPool.execute(() -> {
            List<Bitmap> frames = new ArrayList<>();
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(src.getAbsolutePath());
                int count = 8;
                for (int i = 0; i < count; i++) {
                    if (!dlg.isShowing()) break;
                    long posUs = (long) ((durMs * 1000.0) * ((i + 0.5) / count));
                    Bitmap fr = mmr.getFrameAtTime(posUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (fr != null) {
                        Bitmap sc = Bitmap.createScaledBitmap(fr, 96, 72, true);
                        if (sc != fr) fr.recycle();
                        frames.add(sc);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                try { mmr.release(); } catch (Throwable ignored) {}
            }
            if (!frames.isEmpty()) {
                mainHandler.post(() -> {
                    if (dlg.isShowing()) {
                        extractedFrames.addAll(frames);
                        cutter.setFilmFrames(frames);
                    } else {
                        for (Bitmap b : frames) { try { b.recycle(); } catch (Throwable ignored) {} }
                    }
                });
            }
        });
    }

    LinearLayout transRow = new LinearLayout(this);
    transRow.setOrientation(LinearLayout.HORIZONTAL);
    transRow.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
    trlp.setMargins(0, dp(2), 0, dp(8));

    final Button startJumpBtn = makeBtn("⏮ Start", light ? "#334155" : "#242D3E");
    startJumpBtn.setTextSize(11.5f);
    transRow.addView(startJumpBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));

    final Button playBtn = makeBtn("▶ Play Cut", "#00897B");
    playBtn.setTextSize(13);
    LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(0, dp(42), 1.6f);
    pblp.setMargins(dp(6), 0, dp(6), 0);
    transRow.addView(playBtn, pblp);

    final Button endCheckBtn = makeBtn("End -3s ⏭", light ? "#334155" : "#242D3E");
    endCheckBtn.setTextSize(11.5f);
    transRow.addView(endCheckBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
    root.addView(transRow, trlp);

    LinearLayout presetRow = new LinearLayout(this);
    presetRow.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(33));
    prlp.setMargins(0, 0, 0, dp(6));

    final String[] pLbls = new String[]{"15s", "30s", "60s", "Full", "Loop: ON"};
    final Button[] presetBtns = new Button[pLbls.length];
    for (int i = 0; i < pLbls.length; i++) {
        Button pb = makeBtn(pLbls[i], i == 4 ? "#1565C0" : (light ? "#475569" : "#232B3B"));
        pb.setTextSize(11);
        pb.setPadding(dp(2), 0, dp(2), 0);
        presetBtns[i] = pb;
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, dp(32), i == 4 ? 1.35f : 1f);
        if (i > 0) plp.setMargins(dp(4), 0, 0, 0);
        presetRow.addView(pb, plp);
    }
    root.addView(presetRow, prlp);

    LinearLayout fineRow = new LinearLayout(this);
    fineRow.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(33));
    frlp.setMargins(0, 0, 0, dp(10));

    final String[] fLbls = new String[]{"S-5s", "S-1s", "S+1s", "E-1s", "E+1s", "E+5s"};
    final Button[] fineBtns = new Button[fLbls.length];
    for (int i = 0; i < fLbls.length; i++) {
        Button fb = makeBtn(fLbls[i], light ? "#334155" : "#1F2736");
        fb.setTextSize(10.5f);
        fb.setPadding(dp(1), 0, dp(1), 0);
        fineBtns[i] = fb;
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, dp(32), 1f);
        if (i > 0) flp.setMargins(dp(3), 0, 0, 0);
        fineRow.addView(fb, flp);
    }
    root.addView(fineRow, frlp);

    LinearLayout modeRow = new LinearLayout(this);
    modeRow.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
    mrlp.setMargins(0, 0, 0, dp(10));

    final Button fastModeBtn = makeBtn(isAud ? "⚡ Fast Copy" : "⚡ Fast Cut (Original)", "#263238");
    final Button exactModeBtn = makeBtn(isAud ? "🎵 High MP3 (320k)" : "🎯 Exact Cut (HD)", "#263238");
    fastModeBtn.setTextSize(11.5f);
    exactModeBtn.setTextSize(11.5f);
    modeRow.addView(fastModeBtn, new LinearLayout.LayoutParams(0, dp(36), 1f));
    LinearLayout.LayoutParams emlp = new LinearLayout.LayoutParams(0, dp(36), 1f);
    emlp.setMargins(dp(6), 0, 0, 0);
    modeRow.addView(exactModeBtn, emlp);
    root.addView(modeRow, mrlp);

    final Runnable refreshModeBtns = () -> {
        String inactiveHex = light ? "#64748B" : "#232B3B";
        setBtnHex(fastModeBtn, !exactMode[0] ? accHex : inactiveHex);
        setBtnHex(exactModeBtn, exactMode[0] ? accHex : inactiveHex);
    };
    fastModeBtn.setOnClickListener(v -> { exactMode[0] = false; refreshModeBtns.run(); });
    exactModeBtn.setOnClickListener(v -> { exactMode[0] = true; refreshModeBtns.run(); });
    refreshModeBtns.run();

    final Runnable updateLabels = () -> {
        long cutMs = Math.max(1000L, range[1] - range[0]);
        statVals[0].setText(fmtTimeDec(range[0]));
        statVals[1].setText(fmtTimeDec(cutMs));
        statVals[2].setText(fmtTimeDec(range[1]));
        liveTimeBadge.setText(fmtTimePro(range[0]) + " → " + fmtTimePro(range[1]));
        sp().edit().putLong(K_TRIM_START_MS, range[0]).putLong(K_TRIM_END_MS, range[1]).apply();
    };

        final long[] playheadPos = new long[]{range[0]};
        final long[] lastScrubSeekTs = new long[]{0L};

        final Runnable seekToStart = () -> {
            playheadPos[0] = range[0];
            safeSeekPlayer(mpH[0], vvH[0], range[0]);
            cutter.forcePlayhead(range[0]);
        };

        cutter.setData(durMs, range[0], range[1], new ProStudioTimelineView.Listener() {
            @Override
            public void onRangeChanged(long sMs, long eMs, boolean isStartThumb, boolean fromUser) {
                range[0] = sMs;
                range[1] = eMs;
                updateLabels.run();
                long target = isStartThumb ? sMs : Math.max(sMs, eMs - 1200L);
                playheadPos[0] = target;
                safeSeekPlayer(mpH[0], vvH[0], target);
                cutter.forcePlayhead(target);
            }

            @Override
            public void onScrubPlayhead(long posMs, boolean isFinal) {
                playheadPos[0] = posMs;
                liveTimeBadge.setText(fmtTimePro(posMs) + " / " + fmtTimePro(range[1]));
                if (isAud) {
                    audioSubTv.setText((playing[0] ? "Playing  •  " : "Playhead  •  ") + fmtTimeDec(posMs) + " / " + fmtTimeDec(range[1]));
                }
                long now = android.os.SystemClock.uptimeMillis();
                if (isFinal || (now - lastScrubSeekTs[0]) >= 65L) {
                    lastScrubSeekTs[0] = now;
                    safeSeekPlayer(mpH[0], vvH[0], posMs);
                }
            }
        });
    updateLabels.run();

    presetBtns[0].setOnClickListener(v -> {
        range[1] = Math.min(durMs, range[0] + 15000L);
        cutter.setRange(range[0], range[1]); updateLabels.run(); seekToStart.run();
    });
    presetBtns[1].setOnClickListener(v -> {
        range[1] = Math.min(durMs, range[0] + 30000L);
        cutter.setRange(range[0], range[1]); updateLabels.run(); seekToStart.run();
    });
    presetBtns[2].setOnClickListener(v -> {
        range[1] = Math.min(durMs, range[0] + 60000L);
        cutter.setRange(range[0], range[1]); updateLabels.run(); seekToStart.run();
    });
    presetBtns[3].setOnClickListener(v -> {
        range[0] = 0L; range[1] = durMs;
        cutter.setRange(range[0], range[1]); updateLabels.run(); seekToStart.run();
    });
    presetBtns[4].setOnClickListener(v -> {
        loopMode[0] = !loopMode[0];
        presetBtns[4].setText(loopMode[0] ? "Loop: ON" : "Loop: OFF");
        setBtnHex(presetBtns[4], loopMode[0] ? "#1565C0" : (light ? "#64748B" : "#232B3B"));
    });

    final long[] deltas = new long[]{-5000L, -1000L, 1000L, -1000L, 1000L, 5000L};
    for (int i = 0; i < fineBtns.length; i++) {
        final int idx = i;
        fineBtns[i].setOnClickListener(v -> {
            if (idx < 3) {
                range[0] = Math.max(0L, Math.min(range[1] - 1000L, range[0] + deltas[idx]));
                cutter.setRange(range[0], range[1]);
                updateLabels.run();
                safeSeekPlayer(mpH[0], vvH[0], range[0]);
                cutter.setPlayhead(range[0]);
            } else {
                range[1] = Math.max(range[0] + 1000L, Math.min(durMs, range[1] + deltas[idx]));
                cutter.setRange(range[0], range[1]);
                updateLabels.run();
                long previewPos = Math.max(range[0], range[1] - 2000L);
                safeSeekPlayer(mpH[0], vvH[0], previewPos);
                cutter.setPlayhead(previewPos);
            }
        });
    }

        final Runnable[] tickRef = new Runnable[1];
        tickRef[0] = new Runnable() {
            @Override
            public void run() {
                if (!playing[0] || !dlg.isShowing()) return;
                if (cutter.isUserDragging()) {
                    mainHandler.postDelayed(this, 80L);
                    return;
                }
                try {
                    long cur = playheadPos[0];
                    if (isAud && mpH[0] != null) cur = mpH[0].getCurrentPosition();
                    else if (vvH[0] != null) cur = vvH[0].getCurrentPosition();
                    if (cur >= range[1]) {
                        if (loopMode[0]) {
                            playheadPos[0] = range[0];
                            safeSeekPlayer(mpH[0], vvH[0], range[0]);
                            cur = range[0];
                        } else {
                            playing[0] = false;
                            playBtn.setText("▶ Play Cut");
                            try {
                                if (isAud && mpH[0] != null && mpH[0].isPlaying()) mpH[0].pause();
                                else if (vvH[0] != null && vvH[0].isPlaying()) vvH[0].pause();
                            } catch (Throwable ignored) {}
                            playheadPos[0] = range[0];
                            cutter.forcePlayhead(range[0]);
                            return;
                        }
                    } else if (cur < range[0] - 400L) {
                        playheadPos[0] = range[0];
                        safeSeekPlayer(mpH[0], vvH[0], range[0]);
                        cur = range[0];
                    }
                    playheadPos[0] = cur;
                    cutter.setPlayhead(cur);
                    liveTimeBadge.setText(fmtTimePro(cur) + " / " + fmtTimePro(range[1]));
                    if (isAud) {
                        audioSubTv.setText("Playing  •  " + fmtTimeDec(cur) + " / " + fmtTimeDec(range[1]));
                    }
                } catch (Throwable ignored) {}
                mainHandler.postDelayed(this, 80L);
            }
        };

        final Runnable startPlaybackAt = () -> {
            playing[0] = true;
            playBtn.setText("❚❚ Pause");
            try {
                if (isAud && mpH[0] != null) mpH[0].start();
                else if (vvH[0] != null) vvH[0].start();
            } catch (Throwable ignored) {}
            mainHandler.removeCallbacks(tickRef[0]);
            mainHandler.post(tickRef[0]);
        };

        final Runnable togglePlay = () -> {
            if (playing[0]) {
                playing[0] = false;
                playBtn.setText("▶ Play Cut");
                try {
                    if (isAud && mpH[0] != null && mpH[0].isPlaying()) {
                        playheadPos[0] = mpH[0].getCurrentPosition();
                        mpH[0].pause();
                    } else if (vvH[0] != null && vvH[0].isPlaying()) {
                        playheadPos[0] = vvH[0].getCurrentPosition();
                        vvH[0].pause();
                    }
                } catch (Throwable ignored) {}
                if (isAud) {
                    audioSubTv.setText("Paused  •  " + fmtTimeDec(playheadPos[0]) + " / " + fmtTimeDec(range[1]));
                }
            } else {
                long target = cutter.getPlayheadMs();
                if (target < range[0] || target >= range[1] - 250L) {
                    target = range[0];
                }
                playheadPos[0] = target;
                safeSeekPlayer(mpH[0], vvH[0], target);
                cutter.forcePlayhead(target);
                startPlaybackAt.run();
            }
        };

        playBtn.setOnClickListener(v -> togglePlay.run());
        stageBox.setOnClickListener(v -> togglePlay.run());
        startJumpBtn.setOnClickListener(v -> {
            playheadPos[0] = range[0];
            safeSeekPlayer(mpH[0], vvH[0], range[0]);
            cutter.forcePlayhead(range[0]);
            startPlaybackAt.run();
        });
        endCheckBtn.setOnClickListener(v -> {
            long tailPos = Math.max(range[0], range[1] - 3000L);
            playheadPos[0] = tailPos;
            safeSeekPlayer(mpH[0], vvH[0], tailPos);
            cutter.forcePlayhead(tailPos);
            startPlaybackAt.run();
        });

    LinearLayout actRow = new LinearLayout(this);
    actRow.setOrientation(LinearLayout.HORIZONTAL);
    Button saveBtn = makeBtn(isAud ? "✂ Cut & Save Audio" : "✂ Cut & Save Video", accHex);
    saveBtn.setTextSize(13.5f);
    saveBtn.setOnClickListener(v -> {
        playing[0] = false;
        dlg.dismiss();
        clearActiveEditSession(false);
        runTrimPro(src, dispName, range[0], Math.max(range[0] + 1000L, range[1]), exactMode[0], delAfter);
    });
    actRow.addView(saveBtn, new LinearLayout.LayoutParams(0, dp(44), 1.55f));

    Button closeBtn = makeBtn("Band Karo", light ? "#475569" : "#37474F");
    closeBtn.setTextSize(13);
    closeBtn.setOnClickListener(v -> {
        playing[0] = false;
        dlg.dismiss();
        clearActiveEditSession(true);
    });
    LinearLayout.LayoutParams bclp = new LinearLayout.LayoutParams(0, dp(44), 1f);
    bclp.setMargins(dp(8), 0, 0, 0);
    actRow.addView(closeBtn, bclp);
    root.addView(actRow);

    dlg.setOnDismissListener(d -> {
        playing[0] = false;
        mainHandler.removeCallbacks(tickRef[0]);
        if (isAud && mpH[0] != null) {
            try { mpH[0].stop(); mpH[0].release(); } catch (Throwable ignored) {}
        }
        if (vvH[0] != null) {
            try { vvH[0].stopPlayback(); } catch (Throwable ignored) {}
        }
        for (Bitmap b : extractedFrames) {
            try { if (b != null && !b.isRecycled()) b.recycle(); } catch (Throwable ignored) {}
        }
        extractedFrames.clear();
    });
    dlg.setContentView(scroll);
    if (dlg.getWindow() != null) {
        dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        int screenW = getResources().getDisplayMetrics().widthPixels;
        dlg.getWindow().setLayout(Math.round(screenW * 0.95f), ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    activeEditDialog = dlg;
    dlg.show();
}

    private String cleanStem(String name) {
        int dot = name.lastIndexOf('.');
        String s = dot > 0 ? name.substring(0, dot) : name;
        s = s.replaceAll("[^a-zA-Z0-9_\\-]", "_").replaceAll("_+", "_").trim();
        if (s.length() > 30) s = s.substring(0, 30);
        return s.isEmpty() ? "MyTube_Clip" : s;
    }

    private void runStatusCut(final File src, final String dispName, final boolean delAfter) {
        final AlertDialog dlg = showWorkingDialog("30-second WhatsApp Status clips ban rahe hain...", getDurationMs(src));
        worker.execute(() -> {
            File workDir = new File(getCacheDir(), "mt_status_" + System.currentTimeMillis());
            workDir.mkdirs();
            String stem = cleanStem(dispName) + "_" + (System.currentTimeMillis() % 10000);
            String pattern = new File(workDir, stem + "_part%02d.mp4").getAbsolutePath();

            List<String> args = new ArrayList<>();
            Collections.addAll(args, "-i", src.getAbsolutePath(), "-c", "copy", "-map", "0", "-f", "segment", "-segment_time", "30", "-reset_timestamps", "1", pattern);
            boolean ok = runFfmpeg(args);
            if (!ok) {
                List<String> fb = new ArrayList<>();
                Collections.addAll(fb, "-i", src.getAbsolutePath(), "-c:v", "mpeg4", "-q:v", "5", "-c:a", "aac", "-f", "segment", "-segment_time", "30", "-reset_timestamps", "1", pattern);
                ok = runFfmpeg(fb);
            }

            List<File> produced = new ArrayList<>();
            File[] arr = workDir.listFiles();
            if (arr != null) {
                for (File f : arr) {
                    if (f != null && f.getName().endsWith(".mp4") && f.length() > 1024) produced.add(f);
                }
            }
            // Pure-Android Hardware Fallback if FFmpeg produced nothing
            if (produced.isEmpty()) {
                long totalMs = getDurationMs(src);
                int idx = 1;
                for (long s = 0L; s < totalMs; s += 30000L) {
                    long e = Math.min(totalMs, s + 30000L);
                    if (e - s < 800L) break;
                    File part = new File(workDir, String.format(Locale.US, "%s_part%02d.mp4", stem, idx++));
                    if (muxNativeRange(src, part, s, e, false)) produced.add(part);
                }
            }

            Collections.sort(produced, (a, b) -> a.getName().compareTo(b.getName()));
            int savedCount = 0;
            for (File f : produced) {
                if (saveToPublicMyTube(f, "StatusClips", f.getName(), "video/mp4") != null) savedCount++;
                try { f.delete(); } catch (Throwable ignored) {}
            }
            try { workDir.delete(); } catch (Throwable ignored) {}
            if (delAfter) { try { src.delete(); } catch (Throwable ignored) {} }

            final int finalCount = savedCount;
            final String fErr = lastFfmpegErr;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                if (finalCount > 0) {
                    new AlertDialog.Builder(this)
                        .setTitle("Status Clips Ready!")
                        .setMessage(finalCount + " clips 'Download/MyTube/StatusClips' aur Gallery mein save ho gaye hain!")
                        .setPositiveButton("OK", null)
                        .show();
                } else {
                    Toast.makeText(this, "Status cut fail: " + (fErr.isEmpty() ? "Unsupported format" : fErr), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void runVideoToMp3(final File src, final String dispName, final String bitrate, final boolean delAfter) {
        final AlertDialog dlg = showWorkingDialog("Video ko MP3 (" + bitrate + ") mein badal rahe hain...", getDurationMs(src));
        worker.execute(() -> {
            String stem = cleanStem(dispName) + "_" + (System.currentTimeMillis() % 10000);
            File tmpMp3 = new File(getCacheDir(), stem + ".mp3");
            File tmpM4a = new File(getCacheDir(), stem + ".m4a");
            String savedPath = null;

            List<String> args = new ArrayList<>();
            Collections.addAll(args, "-i", src.getAbsolutePath(), "-vn", "-c:a", "libmp3lame", "-b:a", bitrate, tmpMp3.getAbsolutePath());
            boolean ok = runFfmpeg(args) && tmpMp3.exists() && tmpMp3.length() > 1024;
            if (ok) {
                savedPath = saveToPublicMyTube(tmpMp3, "MP3", stem + ".mp3", "audio/mpeg");
            } else {
                List<String> fb = new ArrayList<>();
                Collections.addAll(fb, "-i", src.getAbsolutePath(), "-vn", "-c:a", "aac", "-b:a", bitrate, tmpM4a.getAbsolutePath());
                boolean ok2 = runFfmpeg(fb) && tmpM4a.exists() && tmpM4a.length() > 1024;
                if (!ok2) {
                    ok2 = muxNativeRange(src, tmpM4a, 0L, getDurationMs(src), true);
                }
                if (ok2) {
                    savedPath = saveToPublicMyTube(tmpM4a, "MP3", stem + ".m4a", "audio/mp4");
                }
            }

            try { if (tmpMp3.exists()) tmpMp3.delete(); } catch (Throwable ignored) {}
            try { if (tmpM4a.exists()) tmpM4a.delete(); } catch (Throwable ignored) {}
            if (delAfter) { try { src.delete(); } catch (Throwable ignored) {} }

            final String fSaved = savedPath;
            final String fErr = lastFfmpegErr;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (fSaved != null) {
                    Toast.makeText(this, "Saved: " + fSaved, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "MP3 fail: " + (fErr.isEmpty() ? "Audio track nahi mila" : fErr), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

private void runTrim(final File src, final String dispName, final int startSec, final int endSec, final boolean delAfter) {
    runTrimPro(src, dispName, startSec * 1000L, endSec * 1000L, false, delAfter);
}

private void runTrimPro(final File src, final String dispName, final long startMs, final long endMs, final boolean exactMode, final boolean delAfter) {
    final long sMs = Math.max(0L, startMs);
    final long eMs = Math.max(sMs + 1000L, endMs);
    final long lenMs = eMs - sMs;
    final String ssArg = String.format(Locale.US, "%.2f", sMs / 1000.0);
    final String tArg = String.format(Locale.US, "%.2f", lenMs / 1000.0);
    final AlertDialog dlg = showWorkingDialog("Clip cut ho raha hai (" + fmtTimePro(sMs) + " → " + fmtTimePro(eMs) + ")...", lenMs);

    worker.execute(() -> {
        String low = dispName.toLowerCase(Locale.US);
        final boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav") || low.endsWith(".aac")
            || low.endsWith(".ogg") || low.endsWith(".opus") || low.endsWith(".flac") || low.endsWith(".amr");
        String stem = cleanStem(dispName) + "_cut_" + (System.currentTimeMillis() % 10000);
        String savedPath = null;

        if (isAud) {
            File tmpMp3 = new File(getCacheDir(), stem + ".mp3");
            File tmpM4a = new File(getCacheDir(), stem + ".m4a");
            boolean ok = false;
            if (!exactMode) {
                String ext = getExtWithDot(dispName, ".mp3");
                File tmpFast = new File(getCacheDir(), stem + ext);
                List<String> cpy = new ArrayList<>();
                Collections.addAll(cpy, "-ss", ssArg, "-i", src.getAbsolutePath(), "-t", tArg, "-vn", "-c:a", "copy", tmpFast.getAbsolutePath());
                if (runFfmpeg(cpy) && tmpFast.exists() && tmpFast.length() > 512) {
                    String mime = ".m4a".equals(ext) ? "audio/mp4" : "audio/mpeg";
                    savedPath = saveToPublicMyTube(tmpFast, "MP3", stem + ext, mime);
                    ok = (savedPath != null);
                }
                try { if (tmpFast.exists()) tmpFast.delete(); } catch (Throwable ignored) {}
            }
            if (!ok) {
                List<String> args = new ArrayList<>();
                Collections.addAll(args, "-ss", ssArg, "-i", src.getAbsolutePath(), "-t", tArg, "-vn", "-c:a", "libmp3lame", "-b:a", "320k", tmpMp3.getAbsolutePath());
                ok = runFfmpeg(args) && tmpMp3.exists() && tmpMp3.length() > 512;
                if (!ok) {
                    List<String> cpy = new ArrayList<>();
                    Collections.addAll(cpy, "-ss", ssArg, "-i", src.getAbsolutePath(), "-t", tArg, "-vn", "-c:a", "copy", tmpMp3.getAbsolutePath());
                    ok = runFfmpeg(cpy) && tmpMp3.exists() && tmpMp3.length() > 512;
                }
                if (ok) {
                    savedPath = saveToPublicMyTube(tmpMp3, "MP3", stem + ".mp3", "audio/mpeg");
                } else {
                    List<String> fb = new ArrayList<>();
                    Collections.addAll(fb, "-ss", ssArg, "-i", src.getAbsolutePath(), "-t", tArg, "-vn", "-c:a", "aac", "-b:a", "256k", tmpM4a.getAbsolutePath());
                    boolean ok2 = runFfmpeg(fb) && tmpM4a.exists() && tmpM4a.length() > 512;
                    if (!ok2) ok2 = muxNativeRange(src, tmpM4a, sMs, eMs, true);
                    if (ok2) savedPath = saveToPublicMyTube(tmpM4a, "MP3", stem + ".m4a", "audio/mp4");
                }
            }
            try { if (tmpMp3.exists()) tmpMp3.delete(); } catch (Throwable ignored) {}
            try { if (tmpM4a.exists()) tmpM4a.delete(); } catch (Throwable ignored) {}
        } else {
            File tmpMp4 = new File(getCacheDir(), stem + ".mp4");
            boolean ok = false;
            if (!exactMode) {
                List<String> args = new ArrayList<>();
                Collections.addAll(args, "-ss", ssArg, "-i", src.getAbsolutePath(), "-t", tArg, "-c", "copy", "-avoid_negative_ts", "make_zero", "-movflags", "+faststart", tmpMp4.getAbsolutePath());
                ok = runFfmpeg(args) && tmpMp4.exists() && tmpMp4.length() > 1024;
            } else {
                List<String> h264 = new ArrayList<>();
                Collections.addAll(h264, "-ss", ssArg, "-i", src.getAbsolutePath(), "-t", tArg, "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", tmpMp4.getAbsolutePath());
                ok = runFfmpeg(h264) && tmpMp4.exists() && tmpMp4.length() > 1024;
            }
            if (!ok) {
                List<String> fb = new ArrayList<>();
                Collections.addAll(fb, "-ss", ssArg, "-i", src.getAbsolutePath(), "-t", tArg, "-c:v", "mpeg4", "-q:v", "4", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", tmpMp4.getAbsolutePath());
                ok = runFfmpeg(fb) && tmpMp4.exists() && tmpMp4.length() > 1024;
            }
            if (!ok) {
                ok = muxNativeRange(src, tmpMp4, sMs, eMs, false);
            }
            if (ok) {
                savedPath = saveToPublicMyTube(tmpMp4, "Video", stem + ".mp4", "video/mp4");
            }
            try { if (tmpMp4.exists()) tmpMp4.delete(); } catch (Throwable ignored) {}
        }

        if (delAfter) { try { src.delete(); } catch (Throwable ignored) {} }
        final String fSaved = savedPath;
        final String fErr = lastFfmpegErr;
        mainHandler.post(() -> {
            try { dlg.dismiss(); } catch (Throwable ignored) {}
            if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
            if (fSaved != null) {
                new AlertDialog.Builder(this)
                    .setTitle(isAud ? "Audio Trim Ready!" : "Video Trim Ready!")
                    .setMessage("Clip safely save ho gaya hai:\n" + fSaved + "\n\nDuration: " + fmtTimePro(lenMs))
                    .setPositiveButton("OK", null)
                    .show();
            } else {
                Toast.makeText(this, "Trim fail: " + (fErr.isEmpty() ? "Unsupported format" : fErr), Toast.LENGTH_LONG).show();
            }
        });
    });
}

    private int detectSampleRateHz(File f) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(f.getAbsolutePath());
            int n = ex.getTrackCount();
            for (int i = 0; i < n; i++) {
                MediaFormat fmt = ex.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/") && fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    int sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (sr >= 16000 && sr <= 96000) return sr;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { ex.release(); } catch (Throwable ignored) {}
        }
        return 44100;
    }

    private String buildProFxFilterChain(
        int sampleRate, String preset, int pitchSemi, float speed,
        boolean optBass, boolean optReverb, boolean opt8d, boolean optMaster, boolean fallbackSafe
    ) {
        List<String> f = new ArrayList<>();
        int sr = (sampleRate >= 16000 && sampleRate <= 96000) ? sampleRate : 44100;

        double pFactor = Math.pow(2.0, pitchSemi / 12.0);
        double targetTempo = speed / pFactor;
        if (pitchSemi != 0) {
            int newRate = Math.max(8000, (int) Math.round(sr * pFactor));
            f.add("asetrate=" + newRate);
            f.add("aresample=" + sr);
        }
        if (Math.abs(targetTempo - 1.0) > 0.008) {
            double rem = targetTempo;
            while (rem > 2.0) {
                f.add("atempo=2.0");
                rem /= 2.0;
            }
            while (rem < 0.5) {
                f.add("atempo=0.5");
                rem /= 0.5;
            }
            f.add(String.format(Locale.US, "atempo=%.4f", rem));
        }

        if ("lofi".equals(preset)) {
            f.add("highpass=f=70");
            f.add("lowpass=f=3900");
            f.add("equalizer=f=220:t=q:w=1.2:g=3.5");
        } else if ("voice".equals(preset)) {
            f.add("highpass=f=100");
            if (!fallbackSafe) {
                f.add("afftdn=nf=-25");
            } else {
                f.add("lowpass=f=7500");
            }
            f.add("equalizer=f=2600:t=q:w=1.4:g=3.2");
            f.add("equalizer=f=250:t=q:w=1.2:g=-2.0");
        } else if ("master".equals(preset)) {
            f.add("highpass=f=32");
            f.add("equalizer=f=90:t=q:w=1.1:g=2.2");
            f.add("equalizer=f=3200:t=q:w=1.4:g=2.0");
            f.add("equalizer=f=10000:t=q:w=1.2:g=2.4");
        }

        if (optBass) {
            f.add("bass=g=5.5:f=85:w=0.6");
            f.add("treble=g=1.8:f=6000");
        }
        if (optReverb) {
            f.add("aecho=0.82:0.86:55|110:0.34|0.20");
        }
        if (opt8d) {
            f.add("apulsator=hz=0.14:amount=0.88:mode=sine");
        }
        if (optMaster) {
            if (!fallbackSafe) {
                f.add("loudnorm=I=-14:TP=-1.5:LRA=11");
            } else {
                f.add("dynaudnorm=f=150:g=15");
            }
        }
        if (!f.isEmpty()) {
            f.add("alimiter=limit=0.95");
        }
        return TextUtils.join(",", f);
    }

    private static class ProSlimSliderView extends View {
        interface Listener {
            void onChanged(int progress, boolean fromUser);
            void onStartDrag();
        }

        private int max = 12;
        private int progress = 6;
        private int centerMark = 6;
        private int accentCol = Color.parseColor("#F97316");
        private int trackCol = Color.parseColor("#CBD5E1");
        private boolean dragging = false;
        private Listener listener;

        private final Paint pTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pMark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pThumb = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pThumbStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rTmp = new RectF();
        private final float d;

        ProSlimSliderView(Context ctx, int maxVal, int initVal, int centerVal) {
            super(ctx);
            d = ctx.getResources().getDisplayMetrics().density;
            max = Math.max(1, maxVal);
            progress = Math.max(0, Math.min(max, initVal));
            centerMark = centerVal;
            boolean light = ThemeSyncManager.isLight(ctx);
            accentCol = ThemeSyncManager.getAccentColor(ctx);
            trackCol = light ? Color.parseColor("#DCE3EE") : Color.parseColor("#2A3447");

            pTrack.setColor(trackCol);
            pFill.setColor(accentCol);
            pMark.setColor(light ? Color.parseColor("#94A3B8") : Color.parseColor("#64748B"));
            pHalo.setColor(Color.argb(46, Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)));
            pThumb.setColor(Color.WHITE);
            pThumbStroke.setColor(accentCol);
            pThumbStroke.setStyle(Paint.Style.STROKE);
            pThumbStroke.setStrokeWidth(2.4f * d);
        }

        void setListener(Listener l) { listener = l; }

        void setProgress(int p) {
            int np = Math.max(0, Math.min(max, p));
            if (np != progress) {
                progress = np;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float pad = 12f * d;
            float l = pad;
            float r = Math.max(l + 10f * d, getWidth() - pad);
            float cy = getHeight() * 0.5f;
            float trH = 4.2f * d;

            rTmp.set(l, cy - trH * 0.5f, r, cy + trH * 0.5f);
            c.drawRoundRect(rTmp, trH * 0.5f, trH * 0.5f, pTrack);

            if (centerMark > 0 && centerMark < max) {
                float mx = l + (r - l) * ((float) centerMark / (float) max);
                c.drawCircle(mx, cy, 2.4f * d, pMark);
            }

            float tx = l + (r - l) * ((float) progress / (float) max);
            rTmp.set(l, cy - trH * 0.5f, tx, cy + trH * 0.5f);
            c.drawRoundRect(rTmp, trH * 0.5f, trH * 0.5f, pFill);

            float haloR = dragging ? 13.5f * d : 10.5f * d;
            float thumbR = dragging ? 8.2f * d : 7.0f * d;
            c.drawCircle(tx, cy, haloR, pHalo);
            c.drawCircle(tx, cy, thumbR, pThumb);
            c.drawCircle(tx, cy, thumbR, pThumbStroke);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float pad = 12f * d;
            float l = pad;
            float r = Math.max(l + 10f * d, getWidth() - pad);
            int act = ev.getAction();
            if (act == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                if (listener != null) listener.onStartDrag();
                updateFromX(ev.getX(), l, r);
                return true;
            } else if (act == MotionEvent.ACTION_MOVE) {
                if (dragging) updateFromX(ev.getX(), l, r);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                return true;
            }
            return super.onTouchEvent(ev);
        }

        private void updateFromX(float x, float l, float r) {
            float f = Math.max(0f, Math.min(1f, (x - l) / Math.max(1f, r - l)));
            int np = Math.round(f * max);
            if (np != progress) {
                progress = np;
                invalidate();
                if (listener != null) listener.onChanged(progress, true);
            } else {
                invalidate();
            }
        }
    }

    private void showProAudioFxDialog(final File src, final String dispName, final boolean delAfter) {
        saveActiveEditSession(MODE_FX, src, dispName, delAfter, 0L, 0L);
        final long durMs = getDurationMs(src);
        final int sampleRate = detectSampleRateHz(src);

        String low = dispName.toLowerCase(Locale.US);
        final boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav") || low.endsWith(".aac")
            || low.endsWith(".ogg") || low.endsWith(".opus") || low.endsWith(".flac") || low.endsWith(".amr");

        final boolean light = ThemeSyncManager.isLight(this);
        final int bgCol = ThemeSyncManager.bgColor(this);
        final int cardCol = ThemeSyncManager.cardColor(this);
        final int borderCol = ThemeSyncManager.cardBorderColor(this);
        final int priCol = ThemeSyncManager.textPrimary(this);
        final int secCol = ThemeSyncManager.textSecondary(this);
        final int accCol = ThemeSyncManager.getAccentColor(this);
        final int accSoft = ThemeSyncManager.getAccentSoftBg(this);
        final String accHex = String.format("#%06X", (0xFFFFFF & accCol));
        final String offHex = light ? "#64748B" : "#232B3B";

        final String[] curPreset = new String[]{"slowed"};
        final int[] pitchSemi = new int[]{-1};
        final int[] speedPct = new int[]{85};
        final boolean[] optBass = new boolean[]{false};
        final boolean[] optReverb = new boolean[]{true};
        final boolean[] opt8d = new boolean[]{false};
        final boolean[] optMaster = new boolean[]{true};
        final boolean[] previewing = new boolean[]{false};
        final boolean[] renderingPreview = new boolean[]{false};
        final boolean[] abOriginal = new boolean[]{false};
        final float[] activePreviewSpd = new float[]{1.0f};
        final int[] previewTickSeq = new int[]{0};
        final long maxPreviewStartSec = Math.max(0L, (durMs - 12000L) / 1000L);
        final long[] previewStartSec = new long[]{maxPreviewStartSec >= 6L ? Math.min(maxPreviewStartSec, durMs / 4000L) : 0L};
        final MediaPlayer[] previewMp = new MediaPlayer[1];
        final MediaPlayer[] origPreviewMp = new MediaPlayer[1];
        final File[] previewFile = new File[1];

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dlg.setCancelable(false);

        ScrollView scroll = new ScrollView(this);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(bgCol);
        sheetBg.setCornerRadius(dp(20));
        sheetBg.setStroke(dp(1), borderCol);
        scroll.setBackground(sheetBg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(14));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(this);
        badge.setText("HI-FI PRO FX");
        badge.setTextColor(accCol);
        badge.setTextSize(10);
        badge.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable bBg = new GradientDrawable();
        bBg.setColor(accSoft);
        bBg.setCornerRadius(dp(6));
        bBg.setStroke(dp(1), accCol);
        badge.setBackground(bBg);
        badge.setPadding(dp(7), dp(3), dp(7), dp(3));
        headRow.addView(badge);

        TextView title = new TextView(this);
        title.setText("  Audio FX & Mastering");
        title.setTextColor(priCol);
        title.setTextSize(16);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        headRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView durTv = new TextView(this);
        durTv.setText(fmtTimePro(durMs));
        durTv.setTextColor(secCol);
        durTv.setTextSize(11);
        durTv.setTypeface(null, android.graphics.Typeface.BOLD);
        headRow.addView(durTv);
        root.addView(headRow);

        TextView nameTv = new TextView(this);
        nameTv.setText((isAud ? "♪ " : "🎬 ") + dispName);
        nameTv.setTextColor(secCol);
        nameTv.setTextSize(12);
        nameTv.setMaxLines(1);
        nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        nameTv.setPadding(0, dp(4), 0, dp(10));
        root.addView(nameTv);

        TextView pLbl = new TextView(this);
        pLbl.setText("ONE-TAP STUDIO PRESETS");
        pLbl.setTextColor(secCol);
        pLbl.setTextSize(10.5f);
        pLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        pLbl.setPadding(dp(2), 0, 0, dp(6));
        root.addView(pLbl);

        final String[] presetKeys = new String[]{"slowed", "8d", "lofi", "master", "voice", "custom"};
        final String[] presetNames = new String[]{"Slowed+Rev", "8D Audio", "Lofi Warm", "Master -14", "Voice Clean", "Custom Flat"};
        final Button[] presetBtns = new Button[6];

        for (int row = 0; row < 2; row++) {
            LinearLayout pr = new LinearLayout(this);
            pr.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
            prlp.setMargins(0, 0, 0, dp(6));
            for (int col = 0; col < 3; col++) {
                int idx = row * 3 + col;
                Button pb = makeBtn(presetNames[idx], offHex);
                pb.setTextSize(11.5f);
                pb.setPadding(dp(2), 0, dp(2), 0);
                presetBtns[idx] = pb;
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(36), 1f);
                if (col > 0) blp.setMargins(dp(5), 0, 0, 0);
                pr.addView(pb, blp);
            }
            root.addView(pr, prlp);
        }

        TextView tLbl = new TextView(this);
        tLbl.setText("DSP EFFECTS LAYER (ON / OFF)");
        tLbl.setTextColor(secCol);
        tLbl.setTextSize(10.5f);
        tLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        tLbl.setPadding(dp(2), dp(4), 0, dp(6));
        root.addView(tLbl);

        LinearLayout togRow = new LinearLayout(this);
        togRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        trlp.setMargins(0, 0, 0, dp(10));
        final Button bBass = makeBtn("Deep Bass", offHex);
        final Button bRev = makeBtn("Hall Reverb", offHex);
        final Button b8d = makeBtn("8D Surround", offHex);
        final Button bMast = makeBtn("-14 LUFS", offHex);
        Button[] togBtns = new Button[]{bBass, bRev, b8d, bMast};
        for (int i = 0; i < togBtns.length; i++) {
            togBtns[i].setTextSize(10.5f);
            togBtns[i].setPadding(dp(2), 0, dp(2), 0);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            if (i > 0) tlp.setMargins(dp(4), 0, 0, 0);
            togRow.addView(togBtns[i], tlp);
        }
        root.addView(togRow, trlp);

        LinearLayout sliderCard = new LinearLayout(this);
        sliderCard.setOrientation(LinearLayout.VERTICAL);
        sliderCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable scBg = new GradientDrawable();
        scBg.setColor(cardCol);
        scBg.setCornerRadius(dp(12));
        scBg.setStroke(dp(1), borderCol);
        sliderCard.setBackground(scBg);

        LinearLayout pitchHead = new LinearLayout(this);
        pitchHead.setOrientation(LinearLayout.HORIZONTAL);
        TextView pitchLbl = new TextView(this);
        pitchLbl.setText("Pitch / Scale (Semitones)");
        pitchLbl.setTextColor(priCol);
        pitchLbl.setTextSize(12);
        pitchLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        pitchHead.addView(pitchLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView pitchValTv = new TextView(this);
        pitchValTv.setTextColor(accCol);
        pitchValTv.setTextSize(12);
        pitchValTv.setTypeface(null, android.graphics.Typeface.BOLD);
        pitchHead.addView(pitchValTv);
        sliderCard.addView(pitchHead);

        final ProSlimSliderView pitchSeek = new ProSlimSliderView(this, 12, pitchSemi[0] + 6, 6);
        sliderCard.addView(pitchSeek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));

        LinearLayout speedHead = new LinearLayout(this);
        speedHead.setOrientation(LinearLayout.HORIZONTAL);
        speedHead.setPadding(0, dp(8), 0, 0);
        TextView speedLbl = new TextView(this);
        speedLbl.setText("Speed / Tempo");
        speedLbl.setTextColor(priCol);
        speedLbl.setTextSize(12);
        speedLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        speedHead.addView(speedLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView speedValTv = new TextView(this);
        speedValTv.setTextColor(accCol);
        speedValTv.setTextSize(12);
        speedValTv.setTypeface(null, android.graphics.Typeface.BOLD);
        speedHead.addView(speedValTv);
        sliderCard.addView(speedHead);

        final ProSlimSliderView speedSeek = new ProSlimSliderView(this, 16, (speedPct[0] - 70) / 5, 6);
        sliderCard.addView(speedSeek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));

        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.setMargins(0, 0, 0, dp(10));
        root.addView(sliderCard, sclp);

        LinearLayout prevCard = new LinearLayout(this);
        prevCard.setOrientation(LinearLayout.VERTICAL);
        prevCard.setPadding(dp(11), dp(9), dp(11), dp(10));
        GradientDrawable pcBg = new GradientDrawable();
        pcBg.setColor(cardCol); pcBg.setCornerRadius(dp(12)); pcBg.setStroke(dp(1), borderCol);
        prevCard.setBackground(pcBg);

        final TextView prevPosValTv = new TextView(this);
        if (maxPreviewStartSec >= 4L) {
            LinearLayout posHead = new LinearLayout(this);
            posHead.setOrientation(LinearLayout.HORIZONTAL);
            TextView posLbl = new TextView(this);
            posLbl.setText("Preview Position (12s Sample)");
            posLbl.setTextColor(priCol); posLbl.setTextSize(11.5f); posLbl.setTypeface(null, android.graphics.Typeface.BOLD);
            posHead.addView(posLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            prevPosValTv.setText(fmtTimePro(previewStartSec[0] * 1000L));
            prevPosValTv.setTextColor(accCol); prevPosValTv.setTextSize(11.5f); prevPosValTv.setTypeface(null, android.graphics.Typeface.BOLD);
            posHead.addView(prevPosValTv);
            prevCard.addView(posHead);

            int initStep = (int) Math.max(0L, Math.min(20L, Math.round((previewStartSec[0] * 20.0) / Math.max(1L, maxPreviewStartSec))));
            final ProSlimSliderView posSeek = new ProSlimSliderView(this, 20, initStep, 0);
            posSeek.setListener(new ProSlimSliderView.Listener() {
                @Override public void onChanged(int p, boolean fromUser) {
                    if (fromUser) {
                        previewStartSec[0] = Math.max(0L, Math.min(maxPreviewStartSec, Math.round((p * (double) maxPreviewStartSec) / 20.0)));
                        prevPosValTv.setText(fmtTimePro(previewStartSec[0] * 1000L));
                    }
                }
                @Override public void onStartDrag() {}
            });
            prevCard.addView(posSeek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)));
        }

        final TextView previewStatusTv = new TextView(this);
        previewStatusTv.setText("Live A/B Preview: 12s Hi-Fi FX aur Original side-by-side compare karein");
        previewStatusTv.setTextColor(secCol);
        previewStatusTv.setTextSize(11);
        previewStatusTv.setGravity(Gravity.CENTER);
        previewStatusTv.setPadding(0, dp(2), 0, dp(7));
        prevCard.addView(previewStatusTv);

        LinearLayout prevBtnRow = new LinearLayout(this);
        prevBtnRow.setOrientation(LinearLayout.HORIZONTAL);

        final Button previewBtn = makeBtn("▶ 12s Live FX Preview", "#00897B");
        previewBtn.setTextSize(12.2f);
        prevBtnRow.addView(previewBtn, new LinearLayout.LayoutParams(0, dp(40), 1.35f));

        final Button abBtn = makeBtn("A/B: FX ON", "#1565C0");
        abBtn.setTextSize(11.8f);
        abBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(0, dp(40), 0.95f);
        ablp.setMargins(dp(6), 0, 0, 0);
        prevBtnRow.addView(abBtn, ablp);
        prevCard.addView(prevBtnRow);

        LinearLayout.LayoutParams pclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pclp.setMargins(0, 0, 0, dp(10));
        root.addView(prevCard, pclp);

        final Runnable stopPreview = () -> {
            previewing[0] = false;
            abOriginal[0] = false;
            previewTickSeq[0]++;
            if (previewMp[0] != null) {
                try { previewMp[0].stop(); previewMp[0].release(); } catch (Throwable ignored) {}
                previewMp[0] = null;
            }
            if (origPreviewMp[0] != null) {
                try { origPreviewMp[0].stop(); origPreviewMp[0].release(); } catch (Throwable ignored) {}
                origPreviewMp[0] = null;
            }
            abBtn.setVisibility(View.GONE);
            if (!renderingPreview[0]) previewBtn.setText("▶ 12s Live FX Preview");
        };

        abBtn.setOnClickListener(v -> {
            if (!previewing[0] || previewMp[0] == null) return;
            if (origPreviewMp[0] == null) {
                Toast.makeText(this, "Original compare track load nahi ho paya", Toast.LENGTH_SHORT).show();
                return;
            }
            abOriginal[0] = !abOriginal[0];
            try {
                if (abOriginal[0]) {
                    int fxPos = Math.max(0, previewMp[0].getCurrentPosition());
                    int targetOrig = (int) Math.min(Math.max(0L, durMs - 600L), previewStartSec[0] * 1000L + Math.round(fxPos * activePreviewSpd[0]));
                    origPreviewMp[0].seekTo(targetOrig);
                    previewMp[0].setVolume(0f, 0f);
                    origPreviewMp[0].setVolume(1f, 1f);
                    if (!origPreviewMp[0].isPlaying()) origPreviewMp[0].start();
                    abBtn.setText("A/B: Original");
                    GradientDrawable gd = new GradientDrawable(); gd.setColor(Color.parseColor("#E65100")); gd.setCornerRadius(dp(10));
                    abBtn.setBackground(gd);
                } else {
                    origPreviewMp[0].setVolume(0f, 0f);
                    previewMp[0].setVolume(1f, 1f);
                    if (!previewMp[0].isPlaying()) previewMp[0].start();
                    abBtn.setText("A/B: FX ON");
                    GradientDrawable gd = new GradientDrawable(); gd.setColor(Color.parseColor("#1565C0")); gd.setCornerRadius(dp(10));
                    abBtn.setBackground(gd);
                }
            } catch (Throwable ignored) {}
        });

        final Runnable refreshUi = () -> {
            for (int i = 0; i < presetKeys.length; i++) {
                boolean on = presetKeys[i].equals(curPreset[0]);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(18));
                if (on) {
                    g.setColor(accCol);
                    presetBtns[i].setTextColor(Color.WHITE);
                } else {
                    g.setColor(cardCol);
                    g.setStroke(dp(1), borderCol);
                    presetBtns[i].setTextColor(priCol);
                }
                presetBtns[i].setBackground(g);
            }
            Button[] dBtns = new Button[]{bBass, bRev, b8d, bMast};
            boolean[] dOn = new boolean[]{optBass[0], optReverb[0], opt8d[0], optMaster[0]};
            int[] dCols = new int[]{Color.parseColor("#7B1FA2"), Color.parseColor("#1976D2"), Color.parseColor("#C2185B"), Color.parseColor("#2E7D32")};
            for (int i = 0; i < dBtns.length; i++) {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(16));
                if (dOn[i]) {
                    g.setColor(dCols[i]);
                    dBtns[i].setTextColor(Color.WHITE);
                } else {
                    g.setColor(cardCol);
                    g.setStroke(dp(1), borderCol);
                    dBtns[i].setTextColor(secCol);
                }
                dBtns[i].setBackground(g);
            }
            pitchValTv.setText(pitchSemi[0] == 0 ? "0 st (Normal)" : ((pitchSemi[0] > 0 ? "+" : "") + pitchSemi[0] + " st"));
            speedValTv.setText(String.format(Locale.US, "%.2fx", speedPct[0] / 100.0));
        };

        for (int i = 0; i < presetKeys.length; i++) {
            final String pk = presetKeys[i];
            presetBtns[i].setOnClickListener(v -> {
                stopPreview.run();
                curPreset[0] = pk;
                if ("slowed".equals(pk)) {
                    pitchSemi[0] = -1; speedPct[0] = 85;
                    optBass[0] = false; optReverb[0] = true; opt8d[0] = false; optMaster[0] = true;
                } else if ("8d".equals(pk)) {
                    pitchSemi[0] = 0; speedPct[0] = 100;
                    optBass[0] = false; optReverb[0] = true; opt8d[0] = true; optMaster[0] = true;
                } else if ("lofi".equals(pk)) {
                    pitchSemi[0] = -1; speedPct[0] = 90;
                    optBass[0] = true; optReverb[0] = true; opt8d[0] = false; optMaster[0] = true;
                } else if ("master".equals(pk)) {
                    pitchSemi[0] = 0; speedPct[0] = 100;
                    optBass[0] = false; optReverb[0] = false; opt8d[0] = false; optMaster[0] = true;
                } else if ("voice".equals(pk)) {
                    pitchSemi[0] = 0; speedPct[0] = 100;
                    optBass[0] = false; optReverb[0] = false; opt8d[0] = false; optMaster[0] = true;
                } else {
                    pitchSemi[0] = 0; speedPct[0] = 100;
                    optBass[0] = false; optReverb[0] = false; opt8d[0] = false; optMaster[0] = false;
                }
                pitchSeek.setProgress(pitchSemi[0] + 6);
                speedSeek.setProgress((speedPct[0] - 70) / 5);
                refreshUi.run();
            });
        }

        bBass.setOnClickListener(v -> { stopPreview.run(); optBass[0] = !optBass[0]; refreshUi.run(); });
        bRev.setOnClickListener(v -> { stopPreview.run(); optReverb[0] = !optReverb[0]; refreshUi.run(); });
        b8d.setOnClickListener(v -> { stopPreview.run(); opt8d[0] = !opt8d[0]; refreshUi.run(); });
        bMast.setOnClickListener(v -> { stopPreview.run(); optMaster[0] = !optMaster[0]; refreshUi.run(); });

        pitchSeek.setListener(new ProSlimSliderView.Listener() {
            @Override public void onChanged(int p, boolean fromUser) {
                if (fromUser) {
                    pitchSemi[0] = p - 6;
                    refreshUi.run();
                }
            }
            @Override public void onStartDrag() { stopPreview.run(); }
        });

        speedSeek.setListener(new ProSlimSliderView.Listener() {
            @Override public void onChanged(int p, boolean fromUser) {
                if (fromUser) {
                    speedPct[0] = 70 + p * 5;
                    refreshUi.run();
                }
            }
            @Override public void onStartDrag() { stopPreview.run(); }
        });
        refreshUi.run();

        previewBtn.setOnClickListener(v -> {
            if (renderingPreview[0]) return;
            if (previewing[0]) {
                stopPreview.run();
                previewStatusTv.setText("Preview paused — dubara sunne ya FX badalne ke liye tap karein");
                return;
            }
            renderingPreview[0] = true;
            previewBtn.setText("⏳ 12s Sample Render...");
            previewStatusTv.setText("FFmpeg Hi-Fi DSP apply kar raha hai (" + fmtTimePro(previewStartSec[0] * 1000L) + ")...");

            final String pKey = curPreset[0];
            final int pSemi = pitchSemi[0];
            final float spd = speedPct[0] / 100.0f;
            final boolean fBass = optBass[0], fRev = optReverb[0], f8d = opt8d[0], fMast = optMaster[0];
            final long startSec = previewStartSec[0];

            worker.execute(() -> {
                File outTmp = new File(getCacheDir(), "mt_fx_prev_" + System.currentTimeMillis() + ".m4a");
                String af = buildProFxFilterChain(sampleRate, pKey, pSemi, spd, fBass, fRev, f8d, fMast, false);
                List<String> args = new ArrayList<>();
                Collections.addAll(args, "-ss", String.valueOf(startSec), "-t", "12", "-i", src.getAbsolutePath(), "-vn");
                if (!af.isEmpty()) Collections.addAll(args, "-af", af);
                Collections.addAll(args, "-c:a", "aac", "-b:a", "192k", outTmp.getAbsolutePath());
                boolean ok = runFfmpeg(args) && outTmp.exists() && outTmp.length() > 512;
                if (!ok) {
                    String afSafe = buildProFxFilterChain(sampleRate, pKey, pSemi, spd, fBass, fRev, f8d, fMast, true);
                    List<String> fb = new ArrayList<>();
                    Collections.addAll(fb, "-ss", String.valueOf(startSec), "-t", "12", "-i", src.getAbsolutePath(), "-vn");
                    if (!afSafe.isEmpty()) Collections.addAll(fb, "-af", afSafe);
                    Collections.addAll(fb, "-c:a", "aac", "-b:a", "192k", outTmp.getAbsolutePath());
                    ok = runFfmpeg(fb) && outTmp.exists() && outTmp.length() > 512;
                }
                final boolean fOk = ok;
                final String fErr = lastFfmpegErr;
                mainHandler.post(() -> {
                    renderingPreview[0] = false;
                    if (!dlg.isShowing()) {
                        try { if (outTmp.exists()) outTmp.delete(); } catch (Throwable ignored) {}
                        return;
                    }
                    if (!fOk) {
                        previewBtn.setText("▶ 12s Live FX Preview");
                        previewStatusTv.setText("Preview error: " + (fErr.isEmpty() ? "Audio track nahi mila" : fErr));
                        try { if (outTmp.exists()) outTmp.delete(); } catch (Throwable ignored) {}
                        return;
                    }
                    if (previewFile[0] != null) {
                        try { previewFile[0].delete(); } catch (Throwable ignored) {}
                    }
                    previewFile[0] = outTmp;
                    try {
                        MediaPlayer mp = new MediaPlayer();
                        mp.setDataSource(outTmp.getAbsolutePath());
                        mp.setLooping(true);
                        mp.prepare();
                        mp.setVolume(1f, 1f);
                        mp.start();
                        previewMp[0] = mp;
                        activePreviewSpd[0] = spd;
                        abOriginal[0] = false;

                        try {
                            MediaPlayer omp = new MediaPlayer();
                            omp.setDataSource(src.getAbsolutePath());
                            omp.setLooping(true);
                            omp.prepare();
                            omp.seekTo((int) (startSec * 1000L));
                            omp.setVolume(0f, 0f);
                            omp.start();
                            origPreviewMp[0] = omp;
                            abBtn.setText("A/B: FX ON");
                            GradientDrawable gd = new GradientDrawable(); gd.setColor(Color.parseColor("#1565C0")); gd.setCornerRadius(dp(10));
                            abBtn.setBackground(gd);
                            abBtn.setVisibility(View.VISIBLE);
                        } catch (Throwable ignored) {
                            origPreviewMp[0] = null;
                            abBtn.setVisibility(View.GONE);
                        }

                        previewing[0] = true;
                        previewBtn.setText("⏹ Stop Preview");
                        final int myTick = ++previewTickSeq[0];
                        final int fxDur = Math.max(1000, mp.getDuration());
                        final Runnable[] tickRef = new Runnable[1];
                        tickRef[0] = () -> {
                            if (previewTickSeq[0] != myTick || !previewing[0] || previewMp[0] == null || !dlg.isShowing()) return;
                            try {
                                int cp = Math.max(0, previewMp[0].getCurrentPosition());
                                if (abOriginal[0] && origPreviewMp[0] != null) {
                                    int op = origPreviewMp[0].getCurrentPosition();
                                    if (op >= (int) ((startSec + 12L) * 1000L)) origPreviewMp[0].seekTo((int) (startSec * 1000L));
                                    previewStatusTv.setText("🎵 ORIGINAL · " + fmtTimePro(Math.max(0L, op - startSec * 1000L)) + " / 00:12 (from " + fmtTimePro(startSec * 1000L) + ")");
                                } else {
                                    previewStatusTv.setText("🎧 FX ON · " + fmtTimePro(cp) + " / " + fmtTimePro(fxDur) + " (from " + fmtTimePro(startSec * 1000L) + ")");
                                }
                            } catch (Throwable ignored) {}
                            mainHandler.postDelayed(tickRef[0], 220L);
                        };
                        mainHandler.post(tickRef[0]);
                    } catch (Throwable t) {
                        stopPreview.run();
                        previewStatusTv.setText("Preview play nahi ho paya");
                    }
                });
            });
        });

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        Button saveMainBtn = makeBtn(isAud ? "✨ Save 320k MP3" : "✨ Save FX Video", accHex);
        saveMainBtn.setTextSize(13);
        saveMainBtn.setOnClickListener(v -> {
            stopPreview.run();
            dlg.dismiss();
            clearActiveEditSession(false);
            runProAudioFxExport(src, dispName, sampleRate, curPreset[0], pitchSemi[0], speedPct[0] / 100.0f,
                optBass[0], optReverb[0], opt8d[0], optMaster[0], isAud, delAfter);
        });
        actRow.addView(saveMainBtn, new LinearLayout.LayoutParams(0, dp(44), 1.45f));

        if (!isAud) {
            Button saveAudioOnlyBtn = makeBtn("♪ Save MP3", "#2E7D32");
            saveAudioOnlyBtn.setTextSize(12);
            saveAudioOnlyBtn.setOnClickListener(v -> {
                stopPreview.run();
                dlg.dismiss();
                clearActiveEditSession(false);
                runProAudioFxExport(src, dispName, sampleRate, curPreset[0], pitchSemi[0], speedPct[0] / 100.0f,
                    optBass[0], optReverb[0], opt8d[0], optMaster[0], true, delAfter);
            });
            LinearLayout.LayoutParams aolp = new LinearLayout.LayoutParams(0, dp(44), 1f);
            aolp.setMargins(dp(6), 0, 0, 0);
            actRow.addView(saveAudioOnlyBtn, aolp);
        }

        Button closeBtn = makeBtn("Band", light ? "#475569" : "#37474F");
        closeBtn.setTextSize(12.5f);
        closeBtn.setOnClickListener(v -> {
            stopPreview.run();
            dlg.dismiss();
            clearActiveEditSession(true);
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(74), dp(44));
        clp.setMargins(dp(6), 0, 0, 0);
        actRow.addView(closeBtn, clp);
        root.addView(actRow);

        dlg.setOnDismissListener(d -> {
            stopPreview.run();
            if (previewFile[0] != null) {
                try { previewFile[0].delete(); } catch (Throwable ignored) {}
                previewFile[0] = null;
            }
        });

        dlg.setContentView(scroll);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int screenW = getResources().getDisplayMetrics().widthPixels;
            dlg.getWindow().setLayout(Math.round(screenW * 0.95f), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        activeEditDialog = dlg;
        dlg.show();
    }

    private void runProAudioFxExport(
        final File src, final String dispName, final int sampleRate,
        final String preset, final int pitchSemi, final float speed,
        final boolean optBass, final boolean optReverb, final boolean opt8d, final boolean optMaster,
        final boolean outputAudioOnly, final boolean delAfter
    ) {
        final AlertDialog dlg = showWorkingDialog("Hi-Fi Studio FX render ho raha hai (" + preset.toUpperCase(Locale.US) + ")...", Math.round(getDurationMs(src) / Math.max(0.5f, speed)));
        worker.execute(() -> {
            String stem = cleanStem(dispName) + "_" + preset + "_" + (System.currentTimeMillis() % 10000);
            String savedPath = null;
            String afMain = buildProFxFilterChain(sampleRate, preset, pitchSemi, speed, optBass, optReverb, opt8d, optMaster, false);
            String afSafe = buildProFxFilterChain(sampleRate, preset, pitchSemi, speed, optBass, optReverb, opt8d, optMaster, true);

            if (outputAudioOnly) {
                File tmpMp3 = new File(getCacheDir(), stem + ".mp3");
                File tmpM4a = new File(getCacheDir(), stem + ".m4a");
                List<String> args = new ArrayList<>();
                Collections.addAll(args, "-i", src.getAbsolutePath(), "-vn");
                if (!afMain.isEmpty()) Collections.addAll(args, "-af", afMain);
                Collections.addAll(args, "-c:a", "libmp3lame", "-b:a", "320k", tmpMp3.getAbsolutePath());
                boolean ok = runFfmpeg(args) && tmpMp3.exists() && tmpMp3.length() > 1024;
                if (!ok) {
                    List<String> fb = new ArrayList<>();
                    Collections.addAll(fb, "-i", src.getAbsolutePath(), "-vn");
                    if (!afSafe.isEmpty()) Collections.addAll(fb, "-af", afSafe);
                    Collections.addAll(fb, "-c:a", "libmp3lame", "-b:a", "320k", tmpMp3.getAbsolutePath());
                    ok = runFfmpeg(fb) && tmpMp3.exists() && tmpMp3.length() > 1024;
                }
                if (ok) {
                    savedPath = saveToPublicMyTube(tmpMp3, "ProFX", stem + ".mp3", "audio/mpeg");
                } else {
                    List<String> fb2 = new ArrayList<>();
                    Collections.addAll(fb2, "-i", src.getAbsolutePath(), "-vn");
                    if (!afSafe.isEmpty()) Collections.addAll(fb2, "-af", afSafe);
                    Collections.addAll(fb2, "-c:a", "aac", "-b:a", "256k", tmpM4a.getAbsolutePath());
                    if (runFfmpeg(fb2) && tmpM4a.exists() && tmpM4a.length() > 1024) {
                        savedPath = saveToPublicMyTube(tmpM4a, "ProFX", stem + ".m4a", "audio/mp4");
                    }
                }
                try { if (tmpMp3.exists()) tmpMp3.delete(); } catch (Throwable ignored) {}
                try { if (tmpM4a.exists()) tmpM4a.delete(); } catch (Throwable ignored) {}
            } else {
                File tmpMp4 = new File(getCacheDir(), stem + ".mp4");
                boolean speedChanged = Math.abs(speed - 1.0f) > 0.01f;
                List<String> args = new ArrayList<>();
                Collections.addAll(args, "-i", src.getAbsolutePath());
                if (speedChanged) {
                    String vf = String.format(Locale.US, "setpts=%.4f*PTS", 1.0f / speed);
                    Collections.addAll(args, "-vf", vf, "-c:v", "libx264", "-preset", "veryfast", "-crf", "21");
                } else {
                    Collections.addAll(args, "-c:v", "copy");
                }
                if (!afMain.isEmpty()) Collections.addAll(args, "-af", afMain);
                Collections.addAll(args, "-c:a", "aac", "-b:a", "256k", "-movflags", "+faststart", tmpMp4.getAbsolutePath());
                boolean ok = runFfmpeg(args) && tmpMp4.exists() && tmpMp4.length() > 1024;
                if (!ok) {
                    List<String> fb = new ArrayList<>();
                    Collections.addAll(fb, "-i", src.getAbsolutePath());
                    if (speedChanged) {
                        String vf = String.format(Locale.US, "setpts=%.4f*PTS", 1.0f / speed);
                        Collections.addAll(fb, "-vf", vf, "-c:v", "mpeg4", "-q:v", "4");
                    } else {
                        Collections.addAll(fb, "-c:v", "copy");
                    }
                    if (!afSafe.isEmpty()) Collections.addAll(fb, "-af", afSafe);
                    Collections.addAll(fb, "-c:a", "aac", "-b:a", "256k", "-movflags", "+faststart", tmpMp4.getAbsolutePath());
                    ok = runFfmpeg(fb) && tmpMp4.exists() && tmpMp4.length() > 1024;
                }
                if (ok) {
                    savedPath = saveToPublicMyTube(tmpMp4, "ProFX", stem + ".mp4", "video/mp4");
                }
                try { if (tmpMp4.exists()) tmpMp4.delete(); } catch (Throwable ignored) {}
            }

            if (delAfter) { try { src.delete(); } catch (Throwable ignored) {} }
            final String fSaved = savedPath;
            final String fErr = lastFfmpegErr;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                if (fSaved != null) {
                    new AlertDialog.Builder(this)
                        .setTitle("Hi-Fi Pro FX Ready!")
                        .setMessage("Mastered file safely save ho gayi hai:\n" + fSaved)
                        .setPositiveButton("OK", null)
                        .show();
                } else {
                    Toast.makeText(this, "Pro FX fail: " + (fErr.isEmpty() ? "Audio track nahi mila" : fErr), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private static class VisualizerPreviewView extends View {
        private boolean vertical = true;
        private String style = "bars";
        private int specColor = Color.parseColor("#FF6D00");
        private Bitmap bgBmp = null;
        private Bitmap coverBmp = null;
        private String songTitle = "MyTube Studio";
        private boolean overlayOnly = false;
        private float phase = 0f;

        private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint pShade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pDock = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pSpec = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pSub = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rTmp = new RectF();
        private final float d;

        VisualizerPreviewView(Context ctx) {
            super(ctx);
            d = ctx.getResources().getDisplayMetrics().density;
            pText.setColor(Color.WHITE);
            pText.setFakeBoldText(true);
            pText.setTextAlign(Paint.Align.CENTER);
            pSub.setColor(Color.parseColor("#CBD5E1"));
            pSub.setTextAlign(Paint.Align.CENTER);
            pDock.setColor(Color.argb(145, 6, 10, 18));
        }

        void updateConfig(boolean isVert, String st, int col, Bitmap bg, Bitmap cov, String title, boolean isOverlayOnly) {
            vertical = isVert;
            style = st != null ? st : "bars";
            specColor = col;
            bgBmp = bg;
            coverBmp = cov;
            songTitle = (title != null && !title.trim().isEmpty()) ? title.trim() : "MyTube Studio";
            overlayOnly = isOverlayOnly;
            invalidate();
        }

        void stepAnim() {
            phase += 0.24f;
            if (phase > 628f) phase = 0f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            float fl = 0f, ft = 0f, fw = w, fh = h;
            float fr = fw, fb = fh;

            int save = c.save();
            android.graphics.Path clip = new android.graphics.Path();
            rTmp.set(fl, ft, fr, fb);
            clip.addRoundRect(rTmp, 12f * d, 12f * d, android.graphics.Path.Direction.CW);
            c.clipPath(clip);

            if (!overlayOnly) {
                Bitmap useBg = (bgBmp != null && !bgBmp.isRecycled()) ? bgBmp : coverBmp;
                if (useBg != null && !useBg.isRecycled()) {
                    drawCenterCrop(c, useBg, fl, ft, fw, fh, pBg);
                    pShade.setColor(Color.argb(145, 8, 12, 22));
                    c.drawRect(fl, ft, fr, fb, pShade);
                } else {
                    android.graphics.LinearGradient lg = new android.graphics.LinearGradient(
                        fl, ft, fr, fb,
                        Color.parseColor("#0F172A"),
                        Color.argb(255, Color.red(specColor) / 3, Color.green(specColor) / 3, Color.blue(specColor) / 3 + 28),
                        android.graphics.Shader.TileMode.CLAMP
                    );
                    pShade.setShader(lg);
                    c.drawRect(fl, ft, fr, fb, pShade);
                    pShade.setShader(null);
                }

                float artSize = vertical ? fw * 0.44f : fh * 0.36f;
                float artCx = fl + fw * 0.5f;
                float artTop = vertical ? (ft + fh * 0.12f) : (ft + fh * 0.08f);
                if (coverBmp != null && !coverBmp.isRecycled()) {
                    int s2 = c.save();
                    android.graphics.Path cp = new android.graphics.Path();
                    rTmp.set(artCx - artSize * 0.5f, artTop, artCx + artSize * 0.5f, artTop + artSize);
                    cp.addRoundRect(rTmp, 10f * d, 10f * d, android.graphics.Path.Direction.CW);
                    c.clipPath(cp);
                    drawCenterCrop(c, coverBmp, rTmp.left, rTmp.top, artSize, artSize, pBg);
                    c.restoreToCount(s2);
                } else {
                    pGlow.setColor(Color.argb(45, Color.red(specColor), Color.green(specColor), Color.blue(specColor)));
                    c.drawCircle(artCx, artTop + artSize * 0.5f, artSize * 0.46f, pGlow);
                    pText.setTextSize(artSize * 0.45f);
                    pText.setColor(specColor);
                    c.drawText("♪", artCx, artTop + artSize * 0.66f, pText);
                    pText.setColor(Color.WHITE);
                }

                float titleY = artTop + artSize + (vertical ? 16f * d : 14f * d);
                pText.setTextSize(vertical ? 10.5f * d : 11f * d);
                String shortTitle = songTitle.length() > 26 ? (songTitle.substring(0, 25) + "…") : songTitle;
                c.drawText(shortTitle, artCx, titleY, pText);
                pSub.setTextSize(8f * d);
                c.drawText(vertical ? "9:16 HD REEL / STATUS" : "16:9 HD YOUTUBE", artCx, titleY + 11f * d, pSub);
            }

            float sl = fl + fw * 0.08f;
            float sr = fr - fw * 0.08f;
            float sw = sr - sl;
            float sh = fh * 0.24f;
            float sb = fb - fh * 0.08f;
            float st = sb - sh;
            float midY = (st + sb) * 0.5f;

            rTmp.set(sl - 6f * d, st - 5f * d, sr + 6f * d, sb + 5f * d);
            c.drawRoundRect(rTmp, 8f * d, 8f * d, pDock);

            pSpec.setColor(specColor);
            pSpec.setStyle(Paint.Style.FILL);
            pSpec.setStrokeWidth(2.2f * d);
            pGlow.setColor(Color.argb(80, Color.red(specColor), Color.green(specColor), Color.blue(specColor)));

            int bars = 28;
            float step = sw / bars;
            if ("bars".equals(style)) {
                float bw = Math.max(1.8f * d, step * 0.64f);
                for (int i = 0; i < bars; i++) {
                    float amp = 0.25f + 0.72f * (float) Math.abs(Math.sin(phase + i * 0.48f) * Math.cos(phase * 0.55f + i * 0.21f));
                    float bh = amp * sh;
                    float bx = sl + i * step;
                    rTmp.set(bx, sb - bh, bx + bw, sb);
                    c.drawRoundRect(rTmp, bw * 0.4f, bw * 0.4f, pSpec);
                }
            } else if ("wave".equals(style)) {
                float bw = Math.max(1.8f * d, step * 0.58f);
                for (int i = 0; i < bars; i++) {
                    float env = (float) Math.sin((i + 1) * Math.PI / (bars + 1));
                    float amp = (0.22f + 0.74f * (float) Math.abs(Math.sin(phase * 1.1f + i * 0.42f))) * env;
                    float bh = amp * sh;
                    float bx = sl + i * step;
                    rTmp.set(bx, midY - bh * 0.5f, bx + bw, midY + bh * 0.5f);
                    c.drawRoundRect(rTmp, bw * 0.5f, bw * 0.5f, pSpec);
                }
            } else if ("line".equals(style)) {
                pSpec.setStyle(Paint.Style.STROKE);
                pSpec.setStrokeWidth(2.6f * d);
                android.graphics.Path lp = new android.graphics.Path();
                for (int i = 0; i <= bars; i++) {
                    float lx = sl + i * step;
                    float env = (float) Math.sin(i * Math.PI / bars);
                    float ly = midY + (float) Math.sin(phase * 1.3f + i * 0.55f) * (sh * 0.44f) * env;
                    if (i == 0) lp.moveTo(lx, ly); else lp.lineTo(lx, ly);
                }
                c.drawPath(lp, pSpec);
            } else {
                for (int i = 0; i < bars; i++) {
                    float lx = sl + i * step + step * 0.5f;
                    float env = (float) Math.sin((i + 1) * Math.PI / (bars + 1));
                    float ly = midY + (float) Math.sin(phase * 1.2f + i * 0.58f) * (sh * 0.44f) * env;
                    c.drawCircle(lx, ly, 4.0f * d, pGlow);
                    c.drawCircle(lx, ly, 2.3f * d, pSpec);
                }
            }
            c.restoreToCount(save);
        }

        private static void drawCenterCrop(Canvas c, Bitmap b, float dx, float dy, float dw, float dh, Paint p) {
            float bw = b.getWidth(), bh = b.getHeight();
            if (bw <= 0 || bh <= 0) return;
            float sc = Math.max(dw / bw, dh / bh);
            float rw = bw * sc, rh = bh * sc;
            float ox = dx + (dw - rw) * 0.5f;
            float oy = dy + (dh - rh) * 0.5f;
            c.drawBitmap(b, null, new RectF(ox, oy, ox + rw, oy + rh), p);
        }
    }

    private Bitmap loadSampledBitmapSafe(File f, int maxSide) {
        if (f == null || !f.exists()) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int s = 1;
            while (o.outWidth / s > maxSide || o.outHeight / s > maxSide) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Bitmap extractEmbeddedArtSafe(File f) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(f.getAbsolutePath());
            byte[] raw = mmr.getEmbeddedPicture();
            if (raw != null && raw.length > 0) {
                return BitmapFactory.decodeByteArray(raw, 0, raw.length);
            }
            long[] probes = new long[]{2000000L, 5000000L, 10000000L, 500000L};
            for (long us : probes) {
                Bitmap fr = mmr.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (fr != null && !isMostlyBlackBmp(fr)) return fr;
            }
        } catch (Throwable ignored) {
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
        return null;
    }

    private boolean renderVisualizerBasePng(
        File outPng, int outW, int outH, boolean isVertical,
        int accentCol, Bitmap customBg, Bitmap coverArt, String displayTitle,
        int vx, int vy, int vw, int vh
    ) {
        Bitmap canvasBmp = null;
        try {
            canvasBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(canvasBmp);
            Paint pImg = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            Paint pShade = new Paint(Paint.ANTI_ALIAS_FLAG);

            Bitmap bgSrc = (customBg != null && !customBg.isRecycled()) ? customBg : coverArt;
            if (bgSrc != null && !bgSrc.isRecycled()) {
                float sc = Math.max((float) outW / bgSrc.getWidth(), (float) outH / bgSrc.getHeight());
                float rw = bgSrc.getWidth() * sc, rh = bgSrc.getHeight() * sc;
                c.drawBitmap(bgSrc, null, new RectF((outW - rw) * 0.5f, (outH - rh) * 0.5f, (outW + rw) * 0.5f, (outH + rh) * 0.5f), pImg);
                android.graphics.LinearGradient vig = new android.graphics.LinearGradient(
                    0, 0, 0, outH,
                    new int[]{Color.argb(140, 8, 12, 22), Color.argb(120, 8, 12, 22), Color.argb(225, 6, 9, 18)},
                    new float[]{0f, 0.52f, 1f},
                    android.graphics.Shader.TileMode.CLAMP
                );
                pShade.setShader(vig);
                c.drawRect(0, 0, outW, outH, pShade);
                pShade.setShader(null);
            } else {
                int c2 = Color.rgb(
                    Math.min(255, 18 + Color.red(accentCol) / 4),
                    Math.min(255, 22 + Color.green(accentCol) / 4),
                    Math.min(255, 38 + Color.blue(accentCol) / 3)
                );
                android.graphics.LinearGradient lg = new android.graphics.LinearGradient(
                    0, 0, outW, outH,
                    Color.parseColor("#0B1120"), c2, android.graphics.Shader.TileMode.CLAMP
                );
                pShade.setShader(lg);
                c.drawRect(0, 0, outW, outH, pShade);
                pShade.setShader(null);
            }

            float artSize = isVertical ? 310f : 230f;
            float artCx = outW * 0.5f;
            float artTop = isVertical ? 190f : 72f;
            if (coverArt != null && !coverArt.isRecycled()) {
                Paint pBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
                pBorder.setColor(Color.argb(175, Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)));
                pBorder.setStyle(Paint.Style.STROKE);
                pBorder.setStrokeWidth(6f);
                RectF cardR = new RectF(artCx - artSize * 0.5f, artTop, artCx + artSize * 0.5f, artTop + artSize);
                int sv = c.save();
                android.graphics.Path cp = new android.graphics.Path();
                cp.addRoundRect(cardR, 26f, 26f, android.graphics.Path.Direction.CW);
                c.clipPath(cp);
                float sc = Math.max(artSize / coverArt.getWidth(), artSize / coverArt.getHeight());
                float rw = coverArt.getWidth() * sc, rh = coverArt.getHeight() * sc;
                c.drawBitmap(coverArt, null, new RectF(artCx - rw * 0.5f, artTop + (artSize - rh) * 0.5f, artCx + rw * 0.5f, artTop + (artSize + rh) * 0.5f), pImg);
                c.restoreToCount(sv);
                c.drawRoundRect(cardR, 26f, 26f, pBorder);
            } else if (customBg == null) {
                Paint pRing = new Paint(Paint.ANTI_ALIAS_FLAG);
                pRing.setColor(Color.argb(60, Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)));
                c.drawCircle(artCx, artTop + artSize * 0.5f, artSize * 0.48f, pRing);
                pRing.setStyle(Paint.Style.STROKE);
                pRing.setStrokeWidth(5f);
                pRing.setColor(accentCol);
                c.drawCircle(artCx, artTop + artSize * 0.5f, artSize * 0.42f, pRing);
                Paint pNote = new Paint(Paint.ANTI_ALIAS_FLAG);
                pNote.setColor(Color.WHITE);
                pNote.setTextSize(124f);
                pNote.setTextAlign(Paint.Align.CENTER);
                pNote.setFakeBoldText(true);
                c.drawText("♪", artCx, artTop + artSize * 0.65f, pNote);
            }

            String cleanTitle = displayTitle != null ? displayTitle.replaceAll("\\.[a-zA-Z0-9]{2,5}$", "").replace("_", " ").trim() : "MyTube Studio";
            if (cleanTitle.length() > 36) cleanTitle = cleanTitle.substring(0, 35) + "…";
            Paint pTitle = new Paint(Paint.ANTI_ALIAS_FLAG);
            pTitle.setColor(Color.WHITE);
            pTitle.setTextSize(isVertical ? 36f : 32f);
            pTitle.setFakeBoldText(true);
            pTitle.setTextAlign(Paint.Align.CENTER);
            pTitle.setShadowLayer(10f, 0f, 3f, Color.BLACK);
            float textY = (coverArt != null || customBg == null) ? (artTop + artSize + 64f) : (outH * 0.54f);
            c.drawText(cleanTitle, artCx, textY, pTitle);

            Paint pTag = new Paint(Paint.ANTI_ALIAS_FLAG);
            pTag.setColor(accentCol);
            pTag.setTextSize(isVertical ? 22f : 19f);
            pTag.setFakeBoldText(true);
            pTag.setTextAlign(Paint.Align.CENTER);
            c.drawText("HI-FI AUDIO SPECTRUM", artCx, textY + 34f, pTag);

            Paint pDock = new Paint(Paint.ANTI_ALIAS_FLAG);
            pDock.setColor(Color.argb(150, 6, 10, 18));
            RectF dockR = new RectF(vx - 16f, vy - 14f, vx + vw + 16f, vy + vh + 14f);
            c.drawRoundRect(dockR, 22f, 22f, pDock);
            Paint pDockStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            pDockStroke.setColor(Color.argb(110, Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)));
            pDockStroke.setStyle(Paint.Style.STROKE);
            pDockStroke.setStrokeWidth(2.5f);
            c.drawRoundRect(dockR, 22f, 22f, pDockStroke);

            try (FileOutputStream fos = new FileOutputStream(outPng)) {
                canvasBmp.compress(Bitmap.CompressFormat.PNG, 95, fos);
            }
            return outPng.exists() && outPng.length() > 1024;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (canvasBmp != null) { try { canvasBmp.recycle(); } catch (Throwable ignored) {} }
        }
    }

    private int[] detectVideoResolution(File f) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(f.getAbsolutePath());
            String ws = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String hs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            String rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            int w = ws != null ? Integer.parseInt(ws) : 0;
            int h = hs != null ? Integer.parseInt(hs) : 0;
            int r = rot != null ? Integer.parseInt(rot) : 0;
            if (r == 90 || r == 270) return new int[]{h, w};
            return new int[]{w, h};
        } catch (Throwable ignored) {
            return new int[]{0, 0};
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    private void showVisualizerStudioDialog(final File src, final String dispName, final boolean delAfter) {
        saveActiveEditSession(MODE_VIZ, src, dispName, delAfter, 0L, 0L);
        final long durMs = getDurationMs(src);
        String low = dispName.toLowerCase(Locale.US);
        final boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav") || low.endsWith(".aac")
            || low.endsWith(".ogg") || low.endsWith(".opus") || low.endsWith(".flac") || low.endsWith(".amr");
        final boolean isVidSrc = !isAud;

        final boolean light = ThemeSyncManager.isLight(this);
        final int bgCol = ThemeSyncManager.bgColor(this);
        final int cardCol = ThemeSyncManager.cardColor(this);
        final int borderCol = ThemeSyncManager.cardBorderColor(this);
        final int priCol = ThemeSyncManager.textPrimary(this);
        final int secCol = ThemeSyncManager.textSecondary(this);
        final int accCol = ThemeSyncManager.getAccentColor(this);
        final int accSoft = ThemeSyncManager.getAccentSoftBg(this);
        final String accHex = String.format("#%06X", (0xFFFFFF & accCol));

        int[] vDims = isVidSrc ? detectVideoResolution(src) : new int[]{0, 0};
        final boolean[] isVertical = new boolean[]{isVidSrc ? (vDims[1] >= vDims[0]) : true};
        final boolean[] useLiveVideo = new boolean[]{isVidSrc};
        final String[] curStyle = new String[]{"bars"};
        final int[] clipSec = new int[]{durMs > 70000L ? 30 : 0};
        final String[] colorKeys = new String[]{"0xFF6D00", "0x00E5FF", "0xC084FC", "0xFACC15", "0xFFFFFF"};
        final String[] colorNames = new String[]{"Orange", "Cyan", "Purple", "Gold", "White"};
        final int[] colorInts = new int[]{
            Color.parseColor("#FF6D00"), Color.parseColor("#00E5FF"),
            Color.parseColor("#C084FC"), Color.parseColor("#FACC15"), Color.WHITE
        };
        final int[] colorIdx = new int[]{0};

        final File[] customBgFile = new File[1];
        final Bitmap[] customBgBmp = new Bitmap[1];
        final Bitmap[] coverBmp = new Bitmap[1];
        final VideoView[] liveVvH = new VideoView[1];
        final MediaPlayer[] audMpH = new MediaPlayer[1];
        final boolean[] playing = new boolean[]{isVidSrc};

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dlg.setCancelable(false);

        ScrollView scroll = new ScrollView(this);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(bgCol);
        sheetBg.setCornerRadius(dp(20));
        sheetBg.setStroke(dp(1), borderCol);
        scroll.setBackground(sheetBg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(14));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(this);
        badge.setText("HD VISUALIZER");
        badge.setTextColor(accCol);
        badge.setTextSize(10);
        badge.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable bBg = new GradientDrawable();
        bBg.setColor(accSoft);
        bBg.setCornerRadius(dp(6));
        bBg.setStroke(dp(1), accCol);
        badge.setBackground(bBg);
        badge.setPadding(dp(7), dp(3), dp(7), dp(3));
        headRow.addView(badge);

        TextView title = new TextView(this);
        title.setText("  Spectrum Video Maker");
        title.setTextColor(priCol);
        title.setTextSize(15.5f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        headRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView durTv = new TextView(this);
        durTv.setText(fmtTimePro(durMs));
        durTv.setTextColor(secCol);
        durTv.setTextSize(11);
        durTv.setTypeface(null, android.graphics.Typeface.BOLD);
        headRow.addView(durTv);
        root.addView(headRow);

        TextView nameTv = new TextView(this);
        nameTv.setText((isVidSrc ? "🎬 " : "♪ ") + dispName);
        nameTv.setTextColor(secCol);
        nameTv.setTextSize(12);
        nameTv.setMaxLines(1);
        nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        nameTv.setPadding(0, dp(4), 0, dp(8));
        root.addView(nameTv);

        final FrameLayout prevWrap = new FrameLayout(this);
        GradientDrawable pvBg = new GradientDrawable();
        pvBg.setColor(light ? Color.parseColor("#E8EDF5") : Color.parseColor("#0B0F19"));
        pvBg.setCornerRadius(dp(14));
        pvBg.setStroke(dp(1), borderCol);
        prevWrap.setBackground(pvBg);
        prevWrap.setPadding(dp(6), dp(6), dp(6), dp(6));

        final FrameLayout aspectStage = new FrameLayout(this);
        GradientDrawable asBg = new GradientDrawable();
        asBg.setColor(Color.BLACK);
        asBg.setCornerRadius(dp(12));
        aspectStage.setBackground(asBg);
        aspectStage.setClipToOutline(true);

        if (isVidSrc) {
            VideoView vv = new VideoView(this);
            liveVvH[0] = vv;
            FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            vlp.gravity = Gravity.CENTER;
            aspectStage.addView(vv, vlp);
            vv.setVideoPath(src.getAbsolutePath());
            vv.setOnPreparedListener(mp -> {
                mp.setLooping(true);
                if (playing[0]) mp.start();
            });
        } else {
            try {
                MediaPlayer mp = new MediaPlayer();
                mp.setDataSource(src.getAbsolutePath());
                mp.setLooping(true);
                mp.prepare();
                audMpH[0] = mp;
            } catch (Throwable ignored) {}
        }

        final VisualizerPreviewView previewView = new VisualizerPreviewView(this);
        aspectStage.addView(previewView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView playPill = new TextView(this);
        playPill.setText(isVidSrc ? "❚❚ Live Video" : "▶ Tap to Preview");
        playPill.setTextColor(Color.WHITE);
        playPill.setTextSize(10f);
        playPill.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable ppBg = new GradientDrawable();
        ppBg.setColor(Color.argb(175, 10, 14, 22));
        ppBg.setCornerRadius(dp(10));
        playPill.setBackground(ppBg);
        playPill.setPadding(dp(8), dp(3), dp(8), dp(3));
        FrameLayout.LayoutParams pplp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pplp.gravity = Gravity.TOP | Gravity.END;
        pplp.setMargins(0, dp(6), dp(6), 0);
        aspectStage.addView(playPill, pplp);

        FrameLayout.LayoutParams stageFlp = new FrameLayout.LayoutParams(dp(116), dp(204));
        stageFlp.gravity = Gravity.CENTER;
        prevWrap.addView(aspectStage, stageFlp);

        LinearLayout.LayoutParams pvlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(216));
        pvlp.setMargins(0, 0, 0, dp(10));
        root.addView(prevWrap, pvlp);

        LinearLayout fmtRow = new LinearLayout(this);
        fmtRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        frlp.setMargins(0, 0, 0, dp(8));
        final Button bVert = makeBtn("📱 9:16 Reel / Status", "#232B3B");
        final Button bLand = makeBtn("📺 16:9 YouTube HD", "#232B3B");
        bVert.setTextSize(11.5f);
        bLand.setTextSize(11.5f);
        fmtRow.addView(bVert, new LinearLayout.LayoutParams(0, dp(36), 1f));
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        l2.setMargins(dp(6), 0, 0, 0);
        fmtRow.addView(bLand, l2);
        root.addView(fmtRow, frlp);

        TextView stLbl = new TextView(this);
        stLbl.setText("VISUALIZER STYLE");
        stLbl.setTextColor(secCol);
        stLbl.setTextSize(10.5f);
        stLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        stLbl.setPadding(dp(2), 0, 0, dp(5));
        root.addView(stLbl);

        final String[] styleKeys = new String[]{"bars", "wave", "line", "dots"};
        final String[] styleNames = new String[]{"Neon Bars", "Mirror Wave", "Glow Line", "Pulse Dots"};
        final Button[] styleBtns = new Button[4];
        LinearLayout stRow = new LinearLayout(this);
        stRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        srlp.setMargins(0, 0, 0, dp(8));
        for (int i = 0; i < 4; i++) {
            Button sb = makeBtn(styleNames[i], "#232B3B");
            sb.setTextSize(10.5f);
            sb.setPadding(dp(2), 0, dp(2), 0);
            styleBtns[i] = sb;
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            if (i > 0) slp.setMargins(dp(4), 0, 0, 0);
            stRow.addView(sb, slp);
        }
        root.addView(stRow, srlp);

        TextView clLbl = new TextView(this);
        clLbl.setText("SPECTRUM COLOR");
        clLbl.setTextColor(secCol);
        clLbl.setTextSize(10.5f);
        clLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        clLbl.setPadding(dp(2), 0, 0, dp(5));
        root.addView(clLbl);

        final Button[] colorBtns = new Button[5];
        LinearLayout colRow = new LinearLayout(this);
        colRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32));
        crlp.setMargins(0, 0, 0, dp(8));
        for (int i = 0; i < 5; i++) {
            Button cb = makeBtn(colorNames[i], "#232B3B");
            cb.setTextSize(10.5f);
            cb.setPadding(dp(2), 0, dp(2), 0);
            colorBtns[i] = cb;
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(32), 1f);
            if (i > 0) clp.setMargins(dp(4), 0, 0, 0);
            colRow.addView(cb, clp);
        }
        root.addView(colRow, crlp);

        LinearLayout durRow = new LinearLayout(this);
        durRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams drlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        drlp.setMargins(0, 0, 0, dp(8));
        final int[] durOpts = new int[]{30, 60, 0};
        final String[] durNames = new String[]{"30s Clip", "60s Reel", "Full Length"};
        final Button[] durBtns = new Button[3];
        for (int i = 0; i < 3; i++) {
            Button db = makeBtn(durNames[i], "#232B3B");
            db.setTextSize(11);
            db.setPadding(dp(2), 0, dp(2), 0);
            durBtns[i] = db;
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            if (i > 0) dlp.setMargins(dp(5), 0, 0, 0);
            durRow.addView(db, dlp);
        }
        root.addView(durRow, drlp);

        LinearLayout bgRow = new LinearLayout(this);
        bgRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        brlp.setMargins(0, 0, 0, dp(10));
        final Button pickBgBtn = makeBtn("🖼 Gallery Se Photo Chuno", "#00695C");
        pickBgBtn.setTextSize(11.5f);
        bgRow.addView(pickBgBtn, new LinearLayout.LayoutParams(0, dp(36), 1.5f));
        final Button clearBgBtn = makeBtn(isVidSrc ? "🎬 Live Video" : "Auto Art", "#37474F");
        clearBgBtn.setTextSize(11f);
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(0, dp(36), 0.85f);
        cblp.setMargins(dp(6), 0, 0, 0);
        bgRow.addView(clearBgBtn, cblp);
        root.addView(bgRow, brlp);

        final Runnable refreshVizUi = () -> {
            boolean showLiveVid = isVidSrc && useLiveVideo[0] && customBgFile[0] == null;
            FrameLayout.LayoutParams slp = (FrameLayout.LayoutParams) aspectStage.getLayoutParams();
            if (isVertical[0]) {
                slp.width = dp(115);
                slp.height = dp(204);
            } else {
                int maxW = Math.min(dp(310), Math.round(getResources().getDisplayMetrics().widthPixels * 0.82f));
                slp.width = maxW;
                slp.height = Math.round(maxW * 9f / 16f);
            }
            aspectStage.setLayoutParams(slp);

            if (liveVvH[0] != null) {
                liveVvH[0].setVisibility(showLiveVid ? View.VISIBLE : View.GONE);
                if (!showLiveVid) {
                    try { if (liveVvH[0].isPlaying()) liveVvH[0].pause(); } catch (Throwable ignored) {}
                } else if (playing[0]) {
                    try { if (!liveVvH[0].isPlaying()) liveVvH[0].start(); } catch (Throwable ignored) {}
                }
            }
            playPill.setText(playing[0] ? (showLiveVid ? "❚❚ Live Video" : "❚❚ Playing") : "▶ Tap to Play");

            Button[] fBtns = new Button[]{bVert, bLand};
            boolean[] fOn = new boolean[]{isVertical[0], !isVertical[0]};
            for (int i = 0; i < 2; i++) {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(18));
                if (fOn[i]) { g.setColor(accCol); fBtns[i].setTextColor(Color.WHITE); }
                else { g.setColor(cardCol); g.setStroke(dp(1), borderCol); fBtns[i].setTextColor(priCol); }
                fBtns[i].setBackground(g);
            }
            for (int i = 0; i < styleKeys.length; i++) {
                boolean on = styleKeys[i].equals(curStyle[0]);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(16));
                if (on) { g.setColor(Color.parseColor("#00838F")); styleBtns[i].setTextColor(Color.WHITE); }
                else { g.setColor(cardCol); g.setStroke(dp(1), borderCol); styleBtns[i].setTextColor(secCol); }
                styleBtns[i].setBackground(g);
            }
            for (int i = 0; i < colorBtns.length; i++) {
                boolean on = (i == colorIdx[0]);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(16));
                if (on) {
                    g.setColor(i == 4 ? Color.parseColor("#334155") : colorInts[i]);
                    colorBtns[i].setTextColor(i == 1 || i == 3 ? Color.parseColor("#0F172A") : Color.WHITE);
                } else {
                    g.setColor(cardCol); g.setStroke(dp(1), borderCol); colorBtns[i].setTextColor(secCol);
                }
                colorBtns[i].setBackground(g);
            }
            for (int i = 0; i < durBtns.length; i++) {
                boolean on = (durOpts[i] == clipSec[0]);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(16));
                if (on) { g.setColor(Color.parseColor("#1976D2")); durBtns[i].setTextColor(Color.WHITE); }
                else { g.setColor(cardCol); g.setStroke(dp(1), borderCol); durBtns[i].setTextColor(secCol); }
                durBtns[i].setBackground(g);
            }
            pickBgBtn.setText(customBgFile[0] != null ? "✓ Photo Selected (Badlo)" : "🖼 Gallery Se Photo Chuno");
            previewView.updateConfig(isVertical[0], curStyle[0], colorInts[colorIdx[0]], customBgBmp[0], coverBmp[0], dispName, showLiveVid);
        };

        aspectStage.setOnClickListener(v -> {
            playing[0] = !playing[0];
            if (isVidSrc && liveVvH[0] != null && useLiveVideo[0] && customBgFile[0] == null) {
                try { if (playing[0]) liveVvH[0].start(); else liveVvH[0].pause(); } catch (Throwable ignored) {}
            } else if (audMpH[0] != null) {
                try { if (playing[0]) audMpH[0].start(); else audMpH[0].pause(); } catch (Throwable ignored) {}
            }
            refreshVizUi.run();
        });

        bVert.setOnClickListener(v -> { isVertical[0] = true; refreshVizUi.run(); });
        bLand.setOnClickListener(v -> { isVertical[0] = false; refreshVizUi.run(); });
        for (int i = 0; i < styleKeys.length; i++) {
            final String sk = styleKeys[i];
            styleBtns[i].setOnClickListener(v -> { curStyle[0] = sk; refreshVizUi.run(); });
        }
        for (int i = 0; i < colorBtns.length; i++) {
            final int ci = i;
            colorBtns[i].setOnClickListener(v -> { colorIdx[0] = ci; refreshVizUi.run(); });
        }
        for (int i = 0; i < durBtns.length; i++) {
            final int ds = durOpts[i];
            durBtns[i].setOnClickListener(v -> { clipSec[0] = ds; refreshVizUi.run(); });
        }

        pickBgBtn.setOnClickListener(v -> {
            vizBgCallback = f -> {
                if (!dlg.isShowing() || f == null) return;
                if (customBgFile[0] != null) { try { customBgFile[0].delete(); } catch (Throwable ignored) {} }
                if (customBgBmp[0] != null) { try { customBgBmp[0].recycle(); } catch (Throwable ignored) {} }
                customBgFile[0] = f;
                customBgBmp[0] = loadSampledBitmapSafe(f, 1280);
                useLiveVideo[0] = false;
                refreshVizUi.run();
            };
            try {
                Intent pickImg = new Intent(Intent.ACTION_GET_CONTENT);
                pickImg.addCategory(Intent.CATEGORY_OPENABLE);
                pickImg.setType("image/*");
                startActivityForResult(Intent.createChooser(pickImg, "Background Photo Chunein"), REQ_PICK_VIZ_BG);
            } catch (Throwable t) {
                Toast.makeText(this, "Gallery open nahi ho payi", Toast.LENGTH_SHORT).show();
            }
        });

        clearBgBtn.setOnClickListener(v -> {
            if (customBgFile[0] != null) { try { customBgFile[0].delete(); } catch (Throwable ignored) {} customBgFile[0] = null; }
            if (customBgBmp[0] != null) { try { customBgBmp[0].recycle(); } catch (Throwable ignored) {} customBgBmp[0] = null; }
            if (isVidSrc) useLiveVideo[0] = true;
            refreshVizUi.run();
        });

        thumbPool.execute(() -> {
            Bitmap art = extractEmbeddedArtSafe(src);
            if (art != null) {
                mainHandler.post(() -> {
                    if (dlg.isShowing()) {
                        coverBmp[0] = art;
                        refreshVizUi.run();
                    } else {
                        try { art.recycle(); } catch (Throwable ignored) {}
                    }
                });
            }
        });

        final Runnable[] animRef = new Runnable[1];
        animRef[0] = new Runnable() {
            @Override public void run() {
                if (!dlg.isShowing()) return;
                if (playing[0] || !isVidSrc) previewView.stepAnim();
                mainHandler.postDelayed(this, 65L);
            }
        };
        refreshVizUi.run();

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        Button renderBtn = makeBtn("🎬 Render HD Visualizer Video", accHex);
        renderBtn.setTextSize(13f);
        renderBtn.setOnClickListener(v -> {
            if (!hasAudioTrack(src)) {
                Toast.makeText(this, "Is video mein audio track nahi hai! Sound wala video ya MP3 gaana chunein.", Toast.LENGTH_LONG).show();
                return;
            }
            final File bgFileSnap = customBgFile[0];
            final boolean liveVidMode = isVidSrc && useLiveVideo[0] && bgFileSnap == null;
            customBgFile[0] = null;
            dlg.dismiss();
            clearActiveEditSession(false);
            runVisualizerVideoExport(
                src, dispName, durMs, liveVidMode, isVertical[0], curStyle[0],
                colorKeys[colorIdx[0]], colorInts[colorIdx[0]],
                clipSec[0], bgFileSnap, delAfter
            );
        });
        actRow.addView(renderBtn, new LinearLayout.LayoutParams(0, dp(44), 1.65f));

        Button closeBtn = makeBtn("Band", light ? "#475569" : "#37474F");
        closeBtn.setTextSize(12.5f);
        closeBtn.setOnClickListener(v -> {
            dlg.dismiss();
            clearActiveEditSession(true);
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(78), dp(44));
        clp.setMargins(dp(8), 0, 0, 0);
        actRow.addView(closeBtn, clp);
        root.addView(actRow);

        dlg.setOnDismissListener(d -> {
            vizBgCallback = null;
            playing[0] = false;
            mainHandler.removeCallbacks(animRef[0]);
            if (liveVvH[0] != null) { try { liveVvH[0].stopPlayback(); } catch (Throwable ignored) {} }
            if (audMpH[0] != null) { try { audMpH[0].stop(); audMpH[0].release(); } catch (Throwable ignored) {} audMpH[0] = null; }
            if (customBgFile[0] != null) { try { customBgFile[0].delete(); } catch (Throwable ignored) {} customBgFile[0] = null; }
            if (customBgBmp[0] != null) { try { customBgBmp[0].recycle(); } catch (Throwable ignored) {} customBgBmp[0] = null; }
            if (coverBmp[0] != null) { try { coverBmp[0].recycle(); } catch (Throwable ignored) {} coverBmp[0] = null; }
        });

        dlg.setContentView(scroll);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int screenW = getResources().getDisplayMetrics().widthPixels;
            dlg.getWindow().setLayout(Math.round(screenW * 0.95f), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        activeEditDialog = dlg;
        dlg.show();
        mainHandler.post(animRef[0]);
    }

    private void runVisualizerVideoExport(
        final File src, final String dispName, final long totalDurMs, final boolean liveVideoBg,
        final boolean isVertical, final String style, final String ffColor, final int colorInt,
        final int maxSec, final File customBgFile, final boolean delAfter
    ) {
        final long expectedMs = (maxSec > 0) ? Math.min(totalDurMs, maxSec * 1000L) : totalDurMs;
        final String fmtLabel = (liveVideoBg ? "Live Video + " : "") + (isVertical ? "9:16 HD Reel" : "16:9 HD YouTube");
        final AlertDialog dlg = showWorkingDialog("HD Visualizer Video render ho raha hai (" + fmtLabel + ")...", expectedMs);

        worker.execute(() -> {
            int outW = isVertical ? 720 : 1280;
            int outH = isVertical ? 1280 : 720;
            int barCnt = isVertical ? 32 : 48;
            int barPitch = isVertical ? 18 : 20;
            int vw = barCnt * barPitch;
            int vh = isVertical ? 210 : 176;
            int vx = (outW - vw) / 2;
            int vy = isVertical ? (outH - vh - 110) : (outH - vh - 46);

            String specCore;
            if ("bars".equals(style)) {
                specCore = String.format(Locale.US,
                    "showfreqs=s=%dx%d:mode=bar:ascale=log:fscale=log:averaging=2:win_size=1024:colors=%s,scale=%d:%d:flags=neighbor,drawgrid=w=%d:h=9999:t=5:c=black,fps=24,format=rgba,colorkey=0x000000:0.10:0.02",
                    barCnt, vh, ffColor, vw, vh, barPitch);
            } else if ("line".equals(style)) {
                specCore = String.format(Locale.US,
                    "showwaves=s=%dx%d:mode=p2p:rate=24:scale=sqrt:draw=full:colors=%s,dilation,format=rgba,colorkey=0x000000:0.10:0.02",
                    vw, vh, ffColor);
            } else if ("dots".equals(style)) {
                specCore = String.format(Locale.US,
                    "showwaves=s=%dx%d:mode=point:rate=24:scale=sqrt:draw=full:colors=%s,dilation,dilation,format=rgba,colorkey=0x000000:0.10:0.02",
                    vw, vh, ffColor);
            } else {
                specCore = String.format(Locale.US,
                    "showwaves=s=%dx%d:mode=cline:rate=24:scale=sqrt:draw=full:colors=%s,format=rgba,colorkey=0x000000:0.10:0.02",
                    vw, vh, ffColor);
            }
            String safeCore = String.format(Locale.US,
                "showwaves=s=%dx%d:mode=cline:rate=24:scale=sqrt:colors=%s,format=rgba,colorkey=0x000000:0.10:0.02",
                vw, vh, ffColor);

            String stem = cleanStem(dispName) + "_viz_" + (isVertical ? "9x16_" : "16x9_") + (System.currentTimeMillis() % 10000);
            File tmpMp4 = new File(getCacheDir(), stem + ".mp4");
            String savedPath = null;

            if (liveVideoBg) {
                String bgPrep = String.format(Locale.US,
                    "[0:v]scale=%d:%d:force_original_aspect_ratio=increase,crop=%d:%d,fps=24,drawbox=x=%d:y=%d:w=%d:h=%d:color=black@0.50:t=fill[bg];",
                    outW, outH, outW, outH, vx - 14, vy - 12, vw + 28, vh + 24);
                String fcMain = bgPrep
                    + "[0:a]asplit=2[a_out][av0];[av0]dynaudnorm=f=75:g=5:m=20,volume=2.0," + specCore + "[vs];"
                    + String.format(Locale.US, "[bg][vs]overlay=%d:%d:shortest=1,format=yuv420p[vout]", vx, vy);
                String fcSafe = bgPrep
                    + "[0:a]asplit=2[a_out][av0];[av0]volume=2.4," + safeCore + "[vs];"
                    + String.format(Locale.US, "[bg][vs]overlay=%d:%d:shortest=1,format=yuv420p[vout]", vx, vy);

                List<String> args = new ArrayList<>();
                Collections.addAll(args, "-i", src.getAbsolutePath());
                if (maxSec > 0) Collections.addAll(args, "-t", String.valueOf(maxSec));
                Collections.addAll(args, "-filter_complex", fcMain,
                    "-map", "[vout]", "-map", "[a_out]",
                    "-c:v", "libx264", "-preset", "ultrafast", "-crf", "22",
                    "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart",
                    tmpMp4.getAbsolutePath());
                boolean ok = runFfmpeg(args) && tmpMp4.exists() && tmpMp4.length() > 4096;
                if (!ok) {
                    List<String> fb = new ArrayList<>();
                    Collections.addAll(fb, "-i", src.getAbsolutePath());
                    if (maxSec > 0) Collections.addAll(fb, "-t", String.valueOf(maxSec));
                    Collections.addAll(fb, "-filter_complex", fcSafe,
                        "-map", "[vout]", "-map", "[a_out]",
                        "-c:v", "mpeg4", "-q:v", "4",
                        "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart",
                        tmpMp4.getAbsolutePath());
                    ok = runFfmpeg(fb) && tmpMp4.exists() && tmpMp4.length() > 4096;
                }
                if (ok) savedPath = saveToPublicMyTube(tmpMp4, "Visualizer", stem + ".mp4", "video/mp4");
            } else {
                File basePng = new File(getCacheDir(), "mt_viz_canvas_" + System.currentTimeMillis() + ".png");
                Bitmap cBg = loadSampledBitmapSafe(customBgFile, 1280);
                Bitmap cov = extractEmbeddedArtSafe(src);
                boolean pngOk = renderVisualizerBasePng(basePng, outW, outH, isVertical, colorInt, cBg, cov, dispName, vx, vy, vw, vh);
                if (cBg != null) { try { cBg.recycle(); } catch (Throwable ignored) {} }
                if (cov != null) { try { cov.recycle(); } catch (Throwable ignored) {} }
                if (customBgFile != null) { try { customBgFile.delete(); } catch (Throwable ignored) {} }

                if (pngOk) {
                    String fcMain = "[1:a]asplit=2[a_out][av0];[av0]dynaudnorm=f=75:g=5:m=20,volume=2.0," + specCore + "[vs];"
                        + String.format(Locale.US, "[0:v][vs]overlay=%d:%d:shortest=1,format=yuv420p[vout]", vx, vy);
                    String fcSafe = "[1:a]asplit=2[a_out][av0];[av0]volume=2.4," + safeCore + "[vs];"
                        + String.format(Locale.US, "[0:v][vs]overlay=%d:%d:shortest=1,format=yuv420p[vout]", vx, vy);

                    List<String> args = new ArrayList<>();
                    Collections.addAll(args, "-loop", "1", "-framerate", "24", "-i", basePng.getAbsolutePath());
                    if (maxSec > 0) Collections.addAll(args, "-t", String.valueOf(maxSec));
                    Collections.addAll(args, "-i", src.getAbsolutePath(), "-filter_complex", fcMain,
                        "-map", "[vout]", "-map", "[a_out]",
                        "-c:v", "libx264", "-preset", "ultrafast", "-tune", "stillimage", "-crf", "22",
                        "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart",
                        tmpMp4.getAbsolutePath());
                    boolean ok = runFfmpeg(args) && tmpMp4.exists() && tmpMp4.length() > 4096;
                    if (!ok) {
                        List<String> fb = new ArrayList<>();
                        Collections.addAll(fb, "-loop", "1", "-framerate", "24", "-i", basePng.getAbsolutePath());
                        if (maxSec > 0) Collections.addAll(fb, "-t", String.valueOf(maxSec));
                        Collections.addAll(fb, "-i", src.getAbsolutePath(), "-filter_complex", fcSafe,
                            "-map", "[vout]", "-map", "[a_out]",
                            "-c:v", "mpeg4", "-q:v", "4",
                            "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart",
                            tmpMp4.getAbsolutePath());
                        ok = runFfmpeg(fb) && tmpMp4.exists() && tmpMp4.length() > 4096;
                    }
                    if (ok) savedPath = saveToPublicMyTube(tmpMp4, "Visualizer", stem + ".mp4", "video/mp4");
                }
                try { if (basePng.exists()) basePng.delete(); } catch (Throwable ignored) {}
            }

            try { if (tmpMp4.exists()) tmpMp4.delete(); } catch (Throwable ignored) {}
            if (delAfter) { try { src.delete(); } catch (Throwable ignored) {} }

            final String fSaved = savedPath;
            final String fErr = lastFfmpegErr;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                if (fSaved != null) {
                    new AlertDialog.Builder(this)
                        .setTitle("HD Visualizer Video Ready!")
                        .setMessage("Video safely Gallery & MyTube mein save ho gaya hai:\n" + fSaved)
                        .setPositiveButton("OK", null)
                        .show();
                } else {
                    Toast.makeText(this, "Visualizer render fail: " + (fErr.isEmpty() ? "Audio track nahi mila" : fErr), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private boolean hasAudioTrack(File f) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(f.getAbsolutePath());
            int n = ex.getTrackCount();
            for (int i = 0; i < n; i++) {
                MediaFormat fmt = ex.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) return true;
            }
        } catch (Throwable ignored) {
        } finally {
            try { ex.release(); } catch (Throwable ignored) {}
        }
        return false;
    }

    private void openQuickAudioPickerForMixer(final android.webkit.ValueCallback<Object[]> onPicked) {
        final boolean light = ThemeSyncManager.isLight(this);
        final int bgCol = ThemeSyncManager.bgColor(this);
        final int cardCol = ThemeSyncManager.cardColor(this);
        final int borderCol = ThemeSyncManager.cardBorderColor(this);
        final int priCol = ThemeSyncManager.textPrimary(this);
        final int secCol = ThemeSyncManager.textSecondary(this);
        final int accCol = ThemeSyncManager.getAccentColor(this);

        final Dialog pickerDlg = new Dialog(this);
        pickerDlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgCol);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), borderCol);
        root.setBackground(bg);

        TextView hdr = new TextView(this);
        hdr.setText("♪ BGM Song / Audio Chuno");
        hdr.setTextColor(priCol);
        hdr.setTextSize(16);
        hdr.setTypeface(null, android.graphics.Typeface.BOLD);
        hdr.setPadding(0, 0, 0, dp(8));
        root.addView(hdr);

        EditText et = new EditText(this);
        et.setHint("Gaana search karein...");
        et.setHintTextColor(secCol);
        et.setTextColor(priCol);
        et.setTextSize(13);
        et.setSingleLine(true);
        GradientDrawable ebg = new GradientDrawable();
        ebg.setColor(cardCol);
        ebg.setCornerRadius(dp(12));
        ebg.setStroke(dp(1), borderCol);
        et.setBackground(ebg);
        et.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        elp.setMargins(0, 0, 0, dp(8));
        root.addView(et, elp);

        final TextView stTv = new TextView(this);
        stTv.setText("Audio songs scan ho rahe hain...");
        stTv.setTextColor(secCol);
        stTv.setTextSize(11);
        stTv.setPadding(dp(2), 0, 0, dp(6));
        root.addView(stTv);

        ScrollView sv = new ScrollView(this);
        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300)));

        Button clBtn = makeBtn("Band", light ? "#475569" : "#37474F");
        clBtn.setOnClickListener(v -> pickerDlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        clp.setMargins(0, dp(8), 0, 0);
        root.addView(clBtn, clp);

        final List<MediaEntry> allAuds = new ArrayList<>();

        final Runnable renderAuds = () -> {
            listBox.removeAllViews();
            String q = et.getText() != null ? et.getText().toString().trim().toLowerCase(Locale.US) : "";
            int shown = 0;
            for (final MediaEntry it : allAuds) {
                if (!q.isEmpty() && !it.name.toLowerCase(Locale.US).contains(q) && !it.folder.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(10), dp(9), dp(10), dp(9));
                GradientDrawable rbg = new GradientDrawable();
                rbg.setColor(cardCol);
                rbg.setCornerRadius(dp(10));
                rbg.setStroke(dp(1), borderCol);
                row.setBackground(rbg);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.setMargins(0, 0, 0, dp(6));

                TextView ic = new TextView(this);
                ic.setText("♪");
                ic.setTextColor(accCol);
                ic.setTextSize(17);
                ic.setTypeface(null, android.graphics.Typeface.BOLD);
                ic.setPadding(0, 0, dp(10), 0);
                row.addView(ic);

                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                TextView nm = new TextView(this);
                nm.setText(it.name);
                nm.setTextColor(priCol);
                nm.setTextSize(12.5f);
                nm.setMaxLines(1);
                nm.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(nm);

                String szTxt = it.size < 1048576L
                    ? String.format(Locale.US, "%.0f KB", it.size / 1024.0)
                    : String.format(Locale.US, "%.1f MB", it.size / 1048576.0);
                TextView meta = new TextView(this);
                meta.setText(it.folder + " • " + szTxt);
                meta.setTextColor(secCol);
                meta.setTextSize(10.5f);
                col.addView(meta);
                row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                row.setOnClickListener(v -> {
                    pickerDlg.dismiss();
                    if (it.file != null && it.file.exists() && it.file.canRead() && it.file.getAbsolutePath().matches("[a-zA-Z0-9_./\\- ]+")) {
                        onPicked.onReceiveValue(new Object[]{it.file, it.name, Boolean.FALSE});
                    } else {
                        final AlertDialog ld = showWorkingDialog("BGM song load ho raha hai...");
                        worker.execute(() -> {
                            String ext = getExtWithDot(it.name, ".mp3");
                            File tmp = new File(getCacheDir(), "mt_mix_bgm_" + System.currentTimeMillis() + ext);
                            boolean ok = false;
                            try {
                                InputStream in = (it.uri != null)
                                    ? getContentResolver().openInputStream(it.uri)
                                    : (it.file != null ? new FileInputStream(it.file) : null);
                                if (in != null) {
                                    try (InputStream srcIn = in; FileOutputStream out = new FileOutputStream(tmp)) {
                                        byte[] buf = new byte[32768];
                                        int n;
                                        while ((n = srcIn.read(buf)) > 0) out.write(buf, 0, n);
                                        ok = tmp.length() > 512;
                                    }
                                }
                            } catch (Throwable ignored) {}
                            final File fOut = ok ? tmp : null;
                            mainHandler.post(() -> {
                                try { ld.dismiss(); } catch (Throwable ignored) {}
                                if (fOut != null) onPicked.onReceiveValue(new Object[]{fOut, it.name, Boolean.TRUE});
                                else Toast.makeText(this, "Audio load nahi ho paya", Toast.LENGTH_SHORT).show();
                            });
                        });
                    }
                });
                listBox.addView(row, rlp);
                shown++;
                if (shown >= 120) break;
            }
            stTv.setText(shown + " audio song(s) mile");
        };

        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { renderAuds.run(); }
        });

        pickerDlg.setContentView(root);
        if (pickerDlg.getWindow() != null) {
            pickerDlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int sw = getResources().getDisplayMetrics().widthPixels;
            pickerDlg.getWindow().setLayout(Math.round(sw * 0.92f), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        pickerDlg.show();

        scanPool.execute(() -> {
            Set<String> seen = new HashSet<>();
            List<MediaEntry> found = new ArrayList<>();
            queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, seen, found, 400);
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File mt = new File(dl, "MyTube");
            if (mt.exists() && mt.isDirectory()) collectDirectFiles(mt, true, 0, seen, found);
            final java.util.Set<String> lkKeys = PrivateLockerActivity.getLockedKeysSnapshot(this);
            final java.util.Set<String> lkNames = PrivateLockerActivity.getLockedFileNamesSnapshot(this);
            found.removeIf(m -> !m.isAudio
                || (m.file != null && PrivateLockerActivity.isFileHiddenByLocker(lkKeys, lkNames, m.file))
                || (m.name != null && (m.name.toLowerCase(Locale.US).startsWith("vplay_") || lkNames.contains(m.name.toLowerCase(Locale.US)))));
            Collections.sort(found, (a, b) -> Long.compare(b.modified, a.modified));
            mainHandler.post(() -> {
                if (!pickerDlg.isShowing()) return;
                allAuds.clear();
                allAuds.addAll(found);
                renderAuds.run();
            });
        });
    }

    private void showVideoAudioMixerDialog(final File src, final String dispName, final boolean delAfter) {
        saveActiveEditSession(MODE_MIX, src, dispName, delAfter, 0L, 0L);
        final long vidDurMs = getDurationMs(src);
        final boolean vidHasAudio = hasAudioTrack(src);

        final boolean light = ThemeSyncManager.isLight(this);
        final int bgCol = ThemeSyncManager.bgColor(this);
        final int cardCol = ThemeSyncManager.cardColor(this);
        final int borderCol = ThemeSyncManager.cardBorderColor(this);
        final int priCol = ThemeSyncManager.textPrimary(this);
        final int secCol = ThemeSyncManager.textSecondary(this);
        final int accCol = ThemeSyncManager.getAccentColor(this);
        final int accSoft = ThemeSyncManager.getAccentSoftBg(this);
        final String accHex = String.format("#%06X", (0xFFFFFF & accCol));

        final File[] bgmFile = new File[1];
        final String[] bgmName = new String[]{""};
        final boolean[] bgmTemp = new boolean[]{false};
        final long[] bgmDurMs = new long[]{0L};

        final int[] vidVolPct = new int[]{vidHasAudio ? 25 : 0};
        final int[] bgmVolPct = new int[]{100};
        final int[] bgmOffsetSec = new int[]{0};
        final boolean[] optFadeIn = new boolean[]{true};
        final boolean[] optFadeOut = new boolean[]{true};
        final boolean[] optLoopBgm = new boolean[]{true};
        final String[] curPreset = new String[]{vidHasAudio ? "voice_bgm" : "mute_swap"};

        final VideoView[] vvH = new VideoView[1];
        final MediaPlayer[] vidMpH = new MediaPlayer[1];
        final MediaPlayer[] bgmMpH = new MediaPlayer[1];
        final boolean[] playing = new boolean[]{false};

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dlg.setCancelable(false);

        ScrollView scroll = new ScrollView(this);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(bgCol);
        sheetBg.setCornerRadius(dp(20));
        sheetBg.setStroke(dp(1), borderCol);
        scroll.setBackground(sheetBg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(14));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(this);
        badge.setText("AUDIO MIXER");
        badge.setTextColor(accCol);
        badge.setTextSize(10);
        badge.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable bBg = new GradientDrawable();
        bBg.setColor(accSoft);
        bBg.setCornerRadius(dp(6));
        bBg.setStroke(dp(1), accCol);
        badge.setBackground(bBg);
        badge.setPadding(dp(7), dp(3), dp(7), dp(3));
        headRow.addView(badge);

        TextView title = new TextView(this);
        title.setText("  BGM Swap & Mix");
        title.setTextColor(priCol);
        title.setTextSize(15.5f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        headRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView durTv = new TextView(this);
        durTv.setText(fmtTimePro(vidDurMs));
        durTv.setTextColor(secCol);
        durTv.setTextSize(11);
        durTv.setTypeface(null, android.graphics.Typeface.BOLD);
        headRow.addView(durTv);
        root.addView(headRow);

        TextView nameTv = new TextView(this);
        nameTv.setText("🎬 " + dispName);
        nameTv.setTextColor(secCol);
        nameTv.setTextSize(12);
        nameTv.setMaxLines(1);
        nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        nameTv.setPadding(0, dp(4), 0, dp(8));
        root.addView(nameTv);

        FrameLayout stageBox = new FrameLayout(this);
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(Color.BLACK);
        stBg.setCornerRadius(dp(14));
        stBg.setStroke(dp(1), borderCol);
        stageBox.setBackground(stBg);
        stageBox.setClipToOutline(true);

        VideoView vv = new VideoView(this);
        vvH[0] = vv;
        FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        vlp.gravity = Gravity.CENTER;
        stageBox.addView(vv, vlp);

        final TextView stageBadge = new TextView(this);
        stageBadge.setText("Tap Preview to Play / Pause Mix");
        stageBadge.setTextColor(Color.WHITE);
        stageBadge.setTextSize(10.5f);
        stageBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(Color.argb(180, 10, 14, 22));
        sbBg.setCornerRadius(dp(6));
        stageBadge.setBackground(sbBg);
        stageBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
        FrameLayout.LayoutParams sblp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.gravity = Gravity.BOTTOM | Gravity.END;
        sblp.setMargins(0, 0, dp(8), dp(8));
        stageBox.addView(stageBadge, sblp);

        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(178));
        stlp.setMargins(0, 0, 0, dp(10));
        root.addView(stageBox, stlp);

        vv.setVideoPath(src.getAbsolutePath());
        vv.setOnPreparedListener(mp -> {
            vidMpH[0] = mp;
            mp.setLooping(true);
            float vol = Math.min(1.0f, vidVolPct[0] / 100f);
            try { mp.setVolume(vol, vol); } catch (Throwable ignored) {}
            try {
                mp.start();
                mainHandler.postDelayed(() -> {
                    try {
                        if (!playing[0] && mp.isPlaying()) {
                            mp.pause();
                            safeSeekPlayer(mp, vv, 0L);
                        }
                    } catch (Throwable ignored) {}
                }, 90L);
            } catch (Throwable ignored) {}
        });

        LinearLayout bgmCard = new LinearLayout(this);
        bgmCard.setOrientation(LinearLayout.VERTICAL);
        bgmCard.setPadding(dp(11), dp(9), dp(11), dp(9));
        GradientDrawable bcBg = new GradientDrawable();
        bcBg.setColor(cardCol);
        bcBg.setCornerRadius(dp(12));
        bcBg.setStroke(dp(1), borderCol);
        bgmCard.setBackground(bcBg);

        final TextView bgmInfoTv = new TextView(this);
        bgmInfoTv.setText("♪ Koi BGM Song select nahi hai (Neeche se chunein)");
        bgmInfoTv.setTextColor(priCol);
        bgmInfoTv.setTextSize(12);
        bgmInfoTv.setTypeface(null, android.graphics.Typeface.BOLD);
        bgmInfoTv.setMaxLines(1);
        bgmInfoTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        bgmInfoTv.setPadding(0, 0, 0, dp(7));
        bgmCard.addView(bgmInfoTv);

        LinearLayout bgmPickRow = new LinearLayout(this);
        bgmPickRow.setOrientation(LinearLayout.HORIZONTAL);
        final Button btnPickList = makeBtn("♪ Phone Songs", "#00695C");
        final Button btnPickSys = makeBtn("📂 File Manager", "#334155");
        btnPickList.setTextSize(11.5f);
        btnPickSys.setTextSize(11.5f);
        bgmPickRow.addView(btnPickList, new LinearLayout.LayoutParams(0, dp(34), 1.25f));
        LinearLayout.LayoutParams bslp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        bslp.setMargins(dp(6), 0, 0, 0);
        bgmPickRow.addView(btnPickSys, bslp);
        bgmCard.addView(bgmPickRow);

        LinearLayout.LayoutParams bclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bclp.setMargins(0, 0, 0, dp(8));
        root.addView(bgmCard, bclp);

        final String[] pKeys = new String[]{"mute_swap", "voice_bgm", "balanced", "vlog"};
        final String[] pNames = new String[]{"Mute Video", "25% Voice", "50/50 Mix", "100% Vlog"};
        final Button[] pBtns = new Button[4];
        LinearLayout pRow = new LinearLayout(this);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32));
        prlp.setMargins(0, 0, 0, dp(8));
        for (int i = 0; i < 4; i++) {
            Button pb = makeBtn(pNames[i], "#232B3B");
            pb.setTextSize(10.5f);
            pb.setPadding(dp(2), 0, dp(2), 0);
            pBtns[i] = pb;
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, dp(32), 1f);
            if (i > 0) plp.setMargins(dp(4), 0, 0, 0);
            pRow.addView(pb, plp);
        }
        root.addView(pRow, prlp);

        LinearLayout mixCard = new LinearLayout(this);
        mixCard.setOrientation(LinearLayout.VERTICAL);
        mixCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable mcBg = new GradientDrawable();
        mcBg.setColor(cardCol);
        mcBg.setCornerRadius(dp(12));
        mcBg.setStroke(dp(1), borderCol);
        mixCard.setBackground(mcBg);

        LinearLayout vvHead = new LinearLayout(this);
        vvHead.setOrientation(LinearLayout.HORIZONTAL);
        TextView vvLbl = new TextView(this);
        vvLbl.setText(vidHasAudio ? "Video Original Audio" : "Video Audio (Silent Video)");
        vvLbl.setTextColor(priCol);
        vvLbl.setTextSize(11.5f);
        vvLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        vvHead.addView(vvLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView vvValTv = new TextView(this);
        vvValTv.setTextColor(accCol);
        vvValTv.setTextSize(11.5f);
        vvValTv.setTypeface(null, android.graphics.Typeface.BOLD);
        vvHead.addView(vvValTv);
        mixCard.addView(vvHead);

        final ProSlimSliderView vidVolSlider = new ProSlimSliderView(this, 150, vidVolPct[0], 100);
        mixCard.addView(vidVolSlider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));

        LinearLayout bvHead = new LinearLayout(this);
        bvHead.setOrientation(LinearLayout.HORIZONTAL);
        bvHead.setPadding(0, dp(4), 0, 0);
        TextView bvLbl = new TextView(this);
        bvLbl.setText("BGM Music Volume");
        bvLbl.setTextColor(priCol);
        bvLbl.setTextSize(11.5f);
        bvLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        bvHead.addView(bvLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView bvValTv = new TextView(this);
        bvValTv.setTextColor(accCol);
        bvValTv.setTextSize(11.5f);
        bvValTv.setTypeface(null, android.graphics.Typeface.BOLD);
        bvHead.addView(bvValTv);
        mixCard.addView(bvHead);

        final ProSlimSliderView bgmVolSlider = new ProSlimSliderView(this, 150, bgmVolPct[0], 100);
        mixCard.addView(bgmVolSlider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));

        LinearLayout offHead = new LinearLayout(this);
        offHead.setOrientation(LinearLayout.HORIZONTAL);
        offHead.setPadding(0, dp(4), 0, 0);
        TextView offLbl = new TextView(this);
        offLbl.setText("BGM Song Start Time");
        offLbl.setTextColor(priCol);
        offLbl.setTextSize(11.5f);
        offLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        offHead.addView(offLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView offValTv = new TextView(this);
        offValTv.setTextColor(accCol);
        offValTv.setTextSize(11.5f);
        offValTv.setTypeface(null, android.graphics.Typeface.BOLD);
        offHead.addView(offValTv);
        mixCard.addView(offHead);

        final ProSlimSliderView offSlider = new ProSlimSliderView(this, 100, 0, 0);
        mixCard.addView(offSlider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));

        LinearLayout.LayoutParams mclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mclp.setMargins(0, 0, 0, dp(8));
        root.addView(mixCard, mclp);

        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32));
        chlp.setMargins(0, 0, 0, dp(8));
        final Button cFadeIn = makeBtn("Fade In 2s", "#232B3B");
        final Button cFadeOut = makeBtn("Fade Out 3s", "#232B3B");
        final Button cLoop = makeBtn("Loop BGM", "#232B3B");
        Button[] optBtns = new Button[]{cFadeIn, cFadeOut, cLoop};
        for (int i = 0; i < 3; i++) {
            optBtns[i].setTextSize(10.5f);
            optBtns[i].setPadding(dp(2), 0, dp(2), 0);
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, dp(32), 1f);
            if (i > 0) olp.setMargins(dp(5), 0, 0, 0);
            chipRow.addView(optBtns[i], olp);
        }
        root.addView(chipRow, chlp);

        final Button previewBtn = makeBtn("▶ Live Mix Preview Dekho / Suno", "#00897B");
        previewBtn.setTextSize(12.5f);
        LinearLayout.LayoutParams pvblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        pvblp.setMargins(0, 0, 0, dp(8));
        root.addView(previewBtn, pvblp);

        final Runnable applyLiveVolumes = () -> {
            float vvF = Math.min(1.0f, vidVolPct[0] / 100f);
            float bvF = Math.min(1.0f, bgmVolPct[0] / 100f);
            if (vidMpH[0] != null) { try { vidMpH[0].setVolume(vvF, vvF); } catch (Throwable ignored) {} }
            if (bgmMpH[0] != null) { try { bgmMpH[0].setVolume(bvF, bvF); } catch (Throwable ignored) {} }
        };

        final Runnable refreshMixUi = () -> {
            for (int i = 0; i < pKeys.length; i++) {
                boolean on = pKeys[i].equals(curPreset[0]);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(16));
                if (on) { g.setColor(accCol); pBtns[i].setTextColor(Color.WHITE); }
                else { g.setColor(cardCol); g.setStroke(dp(1), borderCol); pBtns[i].setTextColor(priCol); }
                pBtns[i].setBackground(g);
            }
            boolean[] flags = new boolean[]{optFadeIn[0], optFadeOut[0], optLoopBgm[0]};
            int[] cols = new int[]{Color.parseColor("#1976D2"), Color.parseColor("#7B1FA2"), Color.parseColor("#2E7D32")};
            for (int i = 0; i < 3; i++) {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(16));
                if (flags[i]) { g.setColor(cols[i]); optBtns[i].setTextColor(Color.WHITE); }
                else { g.setColor(cardCol); g.setStroke(dp(1), borderCol); optBtns[i].setTextColor(secCol); }
                optBtns[i].setBackground(g);
            }
            vvValTv.setText(vidVolPct[0] == 0 ? "Muted (0%)" : (vidVolPct[0] + "%"));
            bvValTv.setText(bgmVolPct[0] + "%");
            offValTv.setText(fmtTimePro(bgmOffsetSec[0] * 1000L));
            applyLiveVolumes.run();
        };

        final Runnable stopMixPreview = () -> {
            playing[0] = false;
            previewBtn.setText("▶ Live Mix Preview Dekho / Suno");
            stageBadge.setText("Paused • Tap to Play Mix");
            try { if (vvH[0] != null && vvH[0].isPlaying()) vvH[0].pause(); } catch (Throwable ignored) {}
            try { if (bgmMpH[0] != null && bgmMpH[0].isPlaying()) bgmMpH[0].pause(); } catch (Throwable ignored) {}
        };

        final Runnable toggleMixPreview = () -> {
            if (playing[0]) {
                stopMixPreview.run();
            } else {
                playing[0] = true;
                previewBtn.setText("❚❚ Pause Live Mix");
                stageBadge.setText(bgmFile[0] != null ? "♪ Live Video + BGM Mix Playing" : "Video Playing (BGM chunein)");
                applyLiveVolumes.run();
                try {
                    if (vvH[0] != null) {
                        safeSeekPlayer(vidMpH[0], vvH[0], 0L);
                        vvH[0].start();
                    }
                } catch (Throwable ignored) {}
                try {
                    if (bgmMpH[0] != null) {
                        safeSeekPlayer(bgmMpH[0], null, bgmOffsetSec[0] * 1000L);
                        bgmMpH[0].start();
                    }
                } catch (Throwable ignored) {}
            }
        };

        final android.webkit.ValueCallback<Object[]> onBgmLoaded = res -> {
            if (!dlg.isShowing() || res == null || res.length < 3) return;
            stopMixPreview.run();
            if (bgmMpH[0] != null) {
                try { bgmMpH[0].stop(); bgmMpH[0].release(); } catch (Throwable ignored) {}
                bgmMpH[0] = null;
            }
            if (bgmTemp[0] && bgmFile[0] != null) {
                try { bgmFile[0].delete(); } catch (Throwable ignored) {}
            }
            bgmFile[0] = (File) res[0];
            bgmName[0] = (String) res[1];
            bgmTemp[0] = Boolean.TRUE.equals(res[2]);
            bgmDurMs[0] = getDurationMs(bgmFile[0]);
            bgmOffsetSec[0] = 0;
            offSlider.setProgress(0);
            bgmInfoTv.setText("♪ " + bgmName[0] + " (" + fmtTimePro(bgmDurMs[0]) + ")");
            try {
                MediaPlayer mp = new MediaPlayer();
                mp.setDataSource(bgmFile[0].getAbsolutePath());
                mp.setLooping(optLoopBgm[0]);
                mp.prepare();
                bgmMpH[0] = mp;
            } catch (Throwable ignored) {}
            refreshMixUi.run();
        };

        btnPickList.setOnClickListener(v -> openQuickAudioPickerForMixer(onBgmLoaded));
        btnPickSys.setOnClickListener(v -> {
            mixAudioCallback = onBgmLoaded;
            try {
                Intent getAud = new Intent(Intent.ACTION_GET_CONTENT);
                getAud.addCategory(Intent.CATEGORY_OPENABLE);
                getAud.setType("audio/*");
                startActivityForResult(Intent.createChooser(getAud, "BGM Audio Chunein"), REQ_PICK_MIX_AUDIO);
            } catch (Throwable t) {
                Toast.makeText(this, "Audio picker open nahi ho paya", Toast.LENGTH_SHORT).show();
            }
        });

        for (int i = 0; i < pKeys.length; i++) {
            final String pk = pKeys[i];
            pBtns[i].setOnClickListener(v -> {
                curPreset[0] = pk;
                if ("mute_swap".equals(pk)) { vidVolPct[0] = 0; bgmVolPct[0] = 100; }
                else if ("voice_bgm".equals(pk)) { vidVolPct[0] = vidHasAudio ? 25 : 0; bgmVolPct[0] = 95; }
                else if ("balanced".equals(pk)) { vidVolPct[0] = vidHasAudio ? 75 : 0; bgmVolPct[0] = 75; }
                else { vidVolPct[0] = vidHasAudio ? 110 : 0; bgmVolPct[0] = 30; }
                vidVolSlider.setProgress(vidVolPct[0]);
                bgmVolSlider.setProgress(bgmVolPct[0]);
                refreshMixUi.run();
            });
        }

        vidVolSlider.setListener(new ProSlimSliderView.Listener() {
            @Override public void onChanged(int p, boolean fromUser) {
                if (fromUser) {
                    curPreset[0] = "custom";
                    vidVolPct[0] = vidHasAudio ? p : 0;
                    refreshMixUi.run();
                }
            }
            @Override public void onStartDrag() {}
        });

        bgmVolSlider.setListener(new ProSlimSliderView.Listener() {
            @Override public void onChanged(int p, boolean fromUser) {
                if (fromUser) {
                    curPreset[0] = "custom";
                    bgmVolPct[0] = p;
                    refreshMixUi.run();
                }
            }
            @Override public void onStartDrag() {}
        });

        offSlider.setListener(new ProSlimSliderView.Listener() {
            @Override public void onChanged(int p, boolean fromUser) {
                if (fromUser && bgmDurMs[0] > 2000L) {
                    long maxOffMs = Math.max(0L, bgmDurMs[0] - 2000L);
                    bgmOffsetSec[0] = (int) ((maxOffMs * p / 100L) / 1000L);
                    offValTv.setText(fmtTimePro(bgmOffsetSec[0] * 1000L));
                    if (bgmMpH[0] != null) {
                        safeSeekPlayer(bgmMpH[0], null, bgmOffsetSec[0] * 1000L);
                    }
                }
            }
            @Override public void onStartDrag() {}
        });

        cFadeIn.setOnClickListener(v -> { optFadeIn[0] = !optFadeIn[0]; refreshMixUi.run(); });
        cFadeOut.setOnClickListener(v -> { optFadeOut[0] = !optFadeOut[0]; refreshMixUi.run(); });
        cLoop.setOnClickListener(v -> {
            optLoopBgm[0] = !optLoopBgm[0];
            if (bgmMpH[0] != null) { try { bgmMpH[0].setLooping(optLoopBgm[0]); } catch (Throwable ignored) {} }
            refreshMixUi.run();
        });

        previewBtn.setOnClickListener(v -> toggleMixPreview.run());
        stageBox.setOnClickListener(v -> toggleMixPreview.run());
        refreshMixUi.run();

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        Button saveBtn = makeBtn("✨ Mix & Save HD Video", accHex);
        saveBtn.setTextSize(13f);
        saveBtn.setOnClickListener(v -> {
            if (bgmFile[0] == null || !bgmFile[0].exists()) {
                Toast.makeText(this, "Pehle upar se koi BGM Audio / Song chunein!", Toast.LENGTH_SHORT).show();
                return;
            }
            stopMixPreview.run();
            final File snapBgm = bgmFile[0];
            final boolean snapBgmTemp = bgmTemp[0];
            bgmFile[0] = null;
            bgmTemp[0] = false;
            dlg.dismiss();
            clearActiveEditSession(false);
            runVideoAudioMixExport(
                src, dispName, vidDurMs, vidHasAudio,
                snapBgm, snapBgmTemp,
                vidVolPct[0], bgmVolPct[0], bgmOffsetSec[0],
                optFadeIn[0], optFadeOut[0], optLoopBgm[0], delAfter
            );
        });
        actRow.addView(saveBtn, new LinearLayout.LayoutParams(0, dp(44), 1.65f));

        Button closeBtn = makeBtn("Band", light ? "#475569" : "#37474F");
        closeBtn.setTextSize(12.5f);
        closeBtn.setOnClickListener(v -> {
            stopMixPreview.run();
            dlg.dismiss();
            clearActiveEditSession(true);
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(78), dp(44));
        clp.setMargins(dp(8), 0, 0, 0);
        actRow.addView(closeBtn, clp);
        root.addView(actRow);

        dlg.setOnDismissListener(d -> {
            mixAudioCallback = null;
            playing[0] = false;
            try { if (vvH[0] != null) vvH[0].stopPlayback(); } catch (Throwable ignored) {}
            if (bgmMpH[0] != null) {
                try { bgmMpH[0].stop(); bgmMpH[0].release(); } catch (Throwable ignored) {}
                bgmMpH[0] = null;
            }
            if (bgmTemp[0] && bgmFile[0] != null) {
                try { bgmFile[0].delete(); } catch (Throwable ignored) {}
                bgmFile[0] = null;
            }
        });

        dlg.setContentView(scroll);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int screenW = getResources().getDisplayMetrics().widthPixels;
            dlg.getWindow().setLayout(Math.round(screenW * 0.95f), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        activeEditDialog = dlg;
        dlg.show();
    }

    private void runVideoAudioMixExport(
        final File vidSrc, final String dispName, final long vidDurMs, final boolean vidHasAudio,
        final File bgmSrc, final boolean delBgmAfter,
        final int vidVolPct, final int bgmVolPct, final int bgmOffsetSec,
        final boolean fadeIn, final boolean fadeOut, final boolean loopBgm, final boolean delVidAfter
    ) {
        final AlertDialog dlg = showWorkingDialog("HD Video + BGM Audio mix ho raha hai (Zero Video Quality Loss)...", vidDurMs);
        worker.execute(() -> {
            String stem = cleanStem(dispName) + "_mix_" + (System.currentTimeMillis() % 10000);
            File tmpMp4 = new File(getCacheDir(), stem + ".mp4");
            String savedPath = null;

            double vidSec = Math.max(1.0, vidDurMs / 1000.0);
            double vVol = Math.max(0.0, vidVolPct / 100.0);
            double bVol = Math.max(0.0, bgmVolPct / 100.0);

            StringBuilder bgmChain = new StringBuilder();
            bgmChain.append(String.format(Locale.US, "volume=%.2f", bVol));
            if (fadeIn && vidSec > 2.5) {
                bgmChain.append(",afade=t=in:st=0:d=2");
            }
            if (fadeOut && vidSec > 3.5) {
                double fd = Math.min(3.0, vidSec * 0.25);
                double st = Math.max(0.0, vidSec - fd);
                bgmChain.append(String.format(Locale.US, ",afade=t=out:st=%.2f:d=%.2f", st, fd));
            }

            boolean mixBoth = vidHasAudio && vidVolPct > 0;
            String fcMain;
            String fcSafe;
            if (mixBoth) {
                fcMain = String.format(Locale.US,
                    "[0:a]volume=%.2f[va];[1:a]%s[ba];[va][ba]amix=inputs=2:duration=first:dropout_transition=2:normalize=0,alimiter=limit=0.95[aout]",
                    vVol, bgmChain.toString());
                fcSafe = String.format(Locale.US,
                    "[0:a]volume=%.2f[va];[1:a]%s[ba];[va][ba]amix=inputs=2:duration=first:dropout_transition=2[aout]",
                    vVol, bgmChain.toString());
            } else {
                fcMain = "[1:a]" + bgmChain.toString() + ",alimiter=limit=0.95[aout]";
                fcSafe = "[1:a]" + bgmChain.toString() + "[aout]";
            }

            List<String> args = new ArrayList<>();
            Collections.addAll(args, "-i", vidSrc.getAbsolutePath());
            if (loopBgm) Collections.addAll(args, "-stream_loop", "-1");
            if (bgmOffsetSec > 0) Collections.addAll(args, "-ss", String.valueOf(bgmOffsetSec));
            Collections.addAll(args, "-i", bgmSrc.getAbsolutePath(),
                "-filter_complex", fcMain,
                "-map", "0:v:0", "-map", "[aout]",
                "-c:v", "copy", "-c:a", "aac", "-b:a", "256k",
                "-shortest", "-movflags", "+faststart",
                tmpMp4.getAbsolutePath());

            boolean ok = runFfmpeg(args) && tmpMp4.exists() && tmpMp4.length() > 1024;
            if (!ok) {
                List<String> fb = new ArrayList<>();
                Collections.addAll(fb, "-i", vidSrc.getAbsolutePath());
                if (bgmOffsetSec > 0) Collections.addAll(fb, "-ss", String.valueOf(bgmOffsetSec));
                Collections.addAll(fb, "-i", bgmSrc.getAbsolutePath(),
                    "-filter_complex", fcSafe,
                    "-map", "0:v:0", "-map", "[aout]",
                    "-c:v", "copy", "-c:a", "aac", "-b:a", "192k",
                    "-shortest", "-movflags", "+faststart",
                    tmpMp4.getAbsolutePath());
                ok = runFfmpeg(fb) && tmpMp4.exists() && tmpMp4.length() > 1024;
            }
            if (ok) {
                savedPath = saveToPublicMyTube(tmpMp4, "AudioMix", stem + ".mp4", "video/mp4");
            }

            try { if (tmpMp4.exists()) tmpMp4.delete(); } catch (Throwable ignored) {}
            if (delBgmAfter) { try { bgmSrc.delete(); } catch (Throwable ignored) {} }
            if (delVidAfter) { try { vidSrc.delete(); } catch (Throwable ignored) {} }

            final String fSaved = savedPath;
            final String fErr = lastFfmpegErr;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                if (fSaved != null) {
                    new AlertDialog.Builder(this)
                        .setTitle("Audio Mix Video Ready!")
                        .setMessage("HD Video naye BGM mix ke saath safely save ho gaya hai:\n" + fSaved)
                        .setPositiveButton("OK", null)
                        .show();
                } else {
                    Toast.makeText(this, "Audio mix fail: " + (fErr.isEmpty() ? "Unsupported format" : fErr), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private static boolean isMostlyBlackBmp(Bitmap b) {
        if (b == null || b.getWidth() < 4 || b.getHeight() < 4) return true;
        int w = b.getWidth(), h = b.getHeight();
        int dark = 0, total = 0;
        for (int y = h / 6; y < h * 5 / 6; y += Math.max(1, h / 6)) {
            for (int x = w / 6; x < w * 5 / 6; x += Math.max(1, w / 6)) {
                int p = b.getPixel(x, y);
                int lum = (Color.red(p) * 3 + Color.green(p) * 6 + Color.blue(p)) / 10;
                if (lum < 18) dark++;
                total++;
            }
        }
        return total > 0 && (dark * 100 / total) >= 85;
    }
}
