package com.clipflowapps.clipflowsaver;

import org.json.JSONArray;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DownloadsLibraryActivity extends Activity {
    public static final String TAB_DOWNLOADING = "downloading";
    private static final String TAB_ALL = "all";
    private static final String TAB_VIDEO = "video";
    private static final String TAB_AUDIO = "audio";
    private static final String TAB_PHOTO = "photo";
    private static final String TAB_PDF = "pdf";
    private static final String PREF_BIN = "mytube_recycle_bin_v1";

    private static class MediaItem {
        final File file;
        final String name;
        final String type;
        final String mime;
        final long size;
        final long modified;
        final String origPath;
        final String folderTag;

        MediaItem(File f, String t, String m, String dispName, String oPath, String fTag, long modTs) {
            file = f;
            name = dispName;
            type = t;
            mime = m;
            size = f.length();
            modified = modTs;
            origPath = oPath;
            folderTag = fTag;
        }
    }

    private interface UriCallback {
        void onUri(Uri uri);
    }

    private String currentTab = TAB_ALL;
    private String searchQuery = "";
    private int sortMode = 0;
    private EditText searchEt;
    private Button sortBtn;
    private TextView storageTitleTv;
    private TextView storageFreeTv;
    private View segVidView, segAudView, segOthView;
    private Button cleanJunkBtn;
    private LinearLayout rootLayout;
    private static final int REQ_DL_MULTI_DEL = 8841;
    private boolean inBinMode = false;
    private boolean selectionMode = false;
    private final java.util.LinkedHashSet<String> selectedPaths = new java.util.LinkedHashSet<>();
    private final List<MediaItem> currentDisplayed = new ArrayList<>();
    private LinearLayout headBar;
    private LinearLayout selectionBar;
    private TextView tvSelCount;
    private Button btnSelAll;
    private LinearLayout multiActionBar;
    private Button closeBtn;
    private final Button[] maBtns = new Button[5];
    private TextView titleTv;
    private TextView infoTxt;
    private LinearLayout tabsRow;
    private android.widget.HorizontalScrollView tabsScroll;
    private LinearLayout activeDlContainer;
    private int lastActiveDlCount = -1;
    private boolean liveDlTickerOn = false;
    private LinearLayout binBar;
    private static final int DL_PAGE_SIZE = 60;
    private int dlVisibleLimit = DL_PAGE_SIZE;
    private String dlLastStateKey = "";
    private boolean dlLoadMoreQueued = false;
    private android.widget.ListView dlListView;
    private android.widget.BaseAdapter dlAdapter;
    private LinearLayout dlHeaderBox;
    private LinearLayout dlFooterBox;
    private Button dlFooterBtn;
    private final List<MediaItem> dlFullRows = new ArrayList<>();
    private final List<MediaItem> dlRows = new ArrayList<>();
    private Runnable dlSearchDebounce;
    private LinearLayout listLayout;
    private Button binToggleBtn;
    private Button btnDownloading, btnAll, btnVid, btnAud, btnPho, btnPdf;
    private final List<MediaItem> allItems = new ArrayList<>();
    private final List<MediaItem> binItems = new ArrayList<>();
    private static final android.util.LruCache<String, Bitmap> DL_THUMB_CACHE = new android.util.LruCache<>(180);
    public static void clearLockedCaches() { try { DL_THUMB_CACHE.evictAll(); } catch (Throwable ignored) {} }
    private final java.util.HashMap<String, LinearLayout> rowCardMap = new java.util.HashMap<>();
    private final java.util.HashMap<String, TextView> rowChkMap = new java.util.HashMap<>();
    private final ExecutorService thumbPool = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private File getBaseDir() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube");
    }

    private File getBinDir() {
        File bin = new File(getBaseDir(), ".RecycleBin");
        if (!bin.exists()) bin.mkdirs();
        File nomedia = new File(bin, ".nomedia");
        if (!nomedia.exists()) {
            try { nomedia.createNewFile(); } catch (Throwable ignored) {}
        }
        return bin;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        rootLayout = root;
        ThemeSyncManager.syncSystemBars(this);
        root.setBackgroundColor(ThemeSyncManager.bgColor(this));
        root.setPadding(dp(12), dp(16), dp(12), dp(12));

        headBar = new LinearLayout(this);
        LinearLayout head = headBar;
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        titleTv = new TextView(this);
        titleTv.setText("My Downloads");
        titleTv.setTextColor(ThemeSyncManager.textPrimary(this));
        titleTv.setTextSize(19);
        head.addView(titleTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        binToggleBtn = makeBtn("Bin (0)", "#4E342E");
        binToggleBtn.setTextSize(12);
        binToggleBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        binToggleBtn.setOnClickListener(v -> {
            if (selectionMode) exitSelectionMode();
            inBinMode = !inBinMode;
            updateModeUi();
            scanAndRender();
        });
        head.addView(binToggleBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));

        Button selStartBtn = makeBtn("Select", ThemeSyncManager.getAccentHex(this));
        selStartBtn.setTextSize(12);
        selStartBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        selStartBtn.setOnClickListener(v -> {
            if (currentDisplayed.isEmpty()) {
                Toast.makeText(this, "Select karne ke liye koi file nahi hai", Toast.LENGTH_SHORT).show();
                return;
            }
            selectionMode = true;
            selectedPaths.clear();
            updateSelectionUi();
            renderList();
        });
        LinearLayout.LayoutParams sslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        sslp.setMargins(dp(6), 0, 0, 0);
        head.addView(selStartBtn, sslp);

        Button refreshBtn = makeBtn("Refresh", "#263238");
        refreshBtn.setTextSize(12);
        refreshBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        refreshBtn.setOnClickListener(v -> scanAndRender());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        rlp.setMargins(dp(6), 0, 0, 0);
        head.addView(refreshBtn, rlp);
        root.addView(head);

        selectionBar = new LinearLayout(this);
        selectionBar.setOrientation(LinearLayout.HORIZONTAL);
        selectionBar.setGravity(Gravity.CENTER_VERTICAL);
        selectionBar.setBackgroundColor(Color.parseColor("#2A1D12"));
        selectionBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        selectionBar.setVisibility(View.GONE);

        Button btnSelClose = makeBtn("✕", "#37474F");
        btnSelClose.setTextSize(14);
        btnSelClose.setOnClickListener(v -> exitSelectionMode());
        selectionBar.addView(btnSelClose, new LinearLayout.LayoutParams(dp(38), dp(36)));

        tvSelCount = new TextView(this);
        tvSelCount.setText("0 selected");
        tvSelCount.setTextColor(Color.WHITE);
        tvSelCount.setTextSize(16);
        tvSelCount.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sclp.setMargins(dp(10), 0, dp(6), 0);
        selectionBar.addView(tvSelCount, sclp);

        btnSelAll = makeBtn("Select All", "#E65100");
        btnSelAll.setTextSize(12);
        btnSelAll.setPadding(dp(10), dp(4), dp(10), dp(4));
        btnSelAll.setOnClickListener(v -> toggleSelectAllDl());
        selectionBar.addView(btnSelAll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        root.addView(selectionBar);

        infoTxt = new TextView(this);
        infoTxt.setTextColor(ThemeSyncManager.textSecondary(this));
        infoTxt.setTextSize(12);
        infoTxt.setPadding(0, dp(4), 0, dp(8));
        root.addView(infoTxt);
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        srlp.setMargins(0, dp(6), 0, dp(6));

        searchEt = new EditText(this);
        searchEt.setHint("Search downloads...");
        searchEt.setSingleLine(true);
        searchEt.setTextSize(13.5f);
        searchEt.setTextColor(ThemeSyncManager.textPrimary(this));
        searchEt.setHintTextColor(ThemeSyncManager.textSecondary(this));
        searchEt.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(ThemeSyncManager.inputBgColor(this));
        sbg.setCornerRadius(dp(12));
        sbg.setStroke(dp(1), ThemeSyncManager.cardBorderColor(this));
        searchEt.setBackground(sbg);
        searchEt.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = (s != null) ? s.toString().trim() : "";
                if (dlSearchDebounce != null) mainHandler.removeCallbacks(dlSearchDebounce);
                if (searchQuery.isEmpty()) { renderList(); }
                else { dlSearchDebounce = () -> renderList(); mainHandler.postDelayed(dlSearchDebounce, 160L); }
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        searchRow.addView(searchEt, new LinearLayout.LayoutParams(0, dp(38), 1f));

        sortBtn = makeBtn("Newest", ThemeSyncManager.getAccentHex(this));
        sortBtn.setTextSize(11.5f);
        sortBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        sortBtn.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % 3;
            sortBtn.setText(sortMode == 0 ? "Newest" : (sortMode == 1 ? "Largest" : "A-Z"));
            applyCurrentSort();
            renderList();
        });
        LinearLayout.LayoutParams solp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        solp.setMargins(dp(6), 0, 0, 0);
        searchRow.addView(sortBtn, solp);
        root.addView(searchRow, srlp);

        LinearLayout storageCard = new LinearLayout(this);
        storageCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(ThemeSyncManager.cardColor(this));
        stBg.setCornerRadius(dp(12));
        stBg.setStroke(dp(1), ThemeSyncManager.cardBorderColor(this));
        storageCard.setBackground(stBg);
        storageCard.setPadding(dp(11), dp(8), dp(11), dp(8));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.setMargins(0, 0, 0, dp(8));

        LinearLayout stTop = new LinearLayout(this);
        stTop.setOrientation(LinearLayout.HORIZONTAL);
        stTop.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout stTextCol = new LinearLayout(this);
        stTextCol.setOrientation(LinearLayout.VERTICAL);
        storageTitleTv = new TextView(this);
        storageTitleTv.setText("MyTube Storage: scanning...");
        storageTitleTv.setTextSize(12f);
        storageTitleTv.setTextColor(ThemeSyncManager.textPrimary(this));
        storageFreeTv = new TextView(this);
        storageFreeTv.setText("");
        storageFreeTv.setTextSize(11f);
        storageFreeTv.setTextColor(ThemeSyncManager.textSecondary(this));
        stTextCol.addView(storageTitleTv);
        stTextCol.addView(storageFreeTv);
        stTop.addView(stTextCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        cleanJunkBtn = makeBtn("Clean Junk", "#2E7D32");
        cleanJunkBtn.setTextSize(11f);
        cleanJunkBtn.setPadding(dp(10), dp(3), dp(10), dp(3));
        cleanJunkBtn.setOnClickListener(v -> runSafeJunkCleaner());
        stTop.addView(cleanJunkBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        storageCard.addView(stTop);

        LinearLayout barWrap = new LinearLayout(this);
        barWrap.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable bwBg = new GradientDrawable();
        bwBg.setColor(ThemeSyncManager.isLight(this) ? Color.parseColor("#E5E9F0") : Color.parseColor("#252D3D"));
        bwBg.setCornerRadius(dp(4));
        barWrap.setBackground(bwBg);
        LinearLayout.LayoutParams bwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(7));
        bwLp.setMargins(0, dp(6), 0, 0);

        segVidView = new View(this);
        segVidView.setBackgroundColor(ThemeSyncManager.getAccentColor(this));
        segAudView = new View(this);
        segAudView.setBackgroundColor(Color.parseColor("#10B981"));
        segOthView = new View(this);
        segOthView.setBackgroundColor(Color.parseColor("#4285F4"));
        barWrap.addView(segVidView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        barWrap.addView(segAudView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f));
        barWrap.addView(segOthView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f));
        storageCard.addView(barWrap, bwLp);
        root.addView(storageCard, stLp);

        tabsScroll = new android.widget.HorizontalScrollView(this);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setBaselineAligned(false);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);

        btnDownloading = makeTabBtn("Downloading", TAB_DOWNLOADING);
        btnAll = makeTabBtn("All", TAB_ALL);
        btnVid = makeTabBtn("Video", TAB_VIDEO);
        btnAud = makeTabBtn("MP3", TAB_AUDIO);
        btnPho = makeTabBtn("Photo", TAB_PHOTO);
        btnPdf = makeTabBtn("PDF", TAB_PDF);

        addTab(tabsRow, btnDownloading, false);
        addTab(tabsRow, btnAll, true);
        addTab(tabsRow, btnVid, true);
        addTab(tabsRow, btnAud, true);
        addTab(tabsRow, btnPho, true);
        addTab(tabsRow, btnPdf, true);
        tabsScroll.addView(tabsRow, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(tabsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        binBar = new LinearLayout(this);
        binBar.setOrientation(LinearLayout.HORIZONTAL);
        binBar.setVisibility(View.GONE);

        Button backBtn = makeBtn("← Downloads", "#1976D2");
        backBtn.setOnClickListener(v -> {
            inBinMode = false;
            updateModeUi();
            scanAndRender();
        });
        binBar.addView(backBtn, new LinearLayout.LayoutParams(0, dp(38), 1f));

        Button emptyBtn = makeBtn("Empty Bin", "#C62828");
        emptyBtn.setOnClickListener(v -> confirmEmptyBin());
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        elp.setMargins(dp(8), 0, 0, 0);
        binBar.addView(emptyBtn, elp);
        root.addView(binBar);

        dlListView = new android.widget.ListView(this);
        dlListView.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        dlListView.setDividerHeight(0);
        dlListView.setPadding(0, dp(10), 0, dp(10));
        dlListView.setClipToPadding(false);

        dlHeaderBox = new LinearLayout(this);
        dlHeaderBox.setOrientation(LinearLayout.VERTICAL);
        dlHeaderBox.setLayoutParams(new android.widget.AbsListView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        listLayout = dlHeaderBox;
        dlListView.addHeaderView(dlHeaderBox, null, false);

        dlFooterBox = new LinearLayout(this);
        dlFooterBox.setOrientation(LinearLayout.VERTICAL);
        dlFooterBox.setPadding(0, dp(4), 0, dp(10));
        dlFooterBox.setLayoutParams(new android.widget.AbsListView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dlFooterBtn = makeBtn("Aur Files Dikhao", ThemeSyncManager.getAccentHex(this));
        dlFooterBtn.setTextSize(12f);
        dlFooterBtn.setVisibility(View.GONE);
        dlFooterBtn.setOnClickListener(v -> loadMoreDlRows());
        dlFooterBox.addView(dlFooterBtn, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));
        dlListView.addFooterView(dlFooterBox, null, false);

        dlAdapter = new android.widget.BaseAdapter() {
            @Override public int getCount() { return dlRows.size(); }
            @Override public Object getItem(int pos) { return dlRows.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                MediaItem it = dlRows.get(pos);
                LinearLayout card = buildItemRow(it, inBinMode);
                ThemeSyncManager.rethemeTextTree(card, DownloadsLibraryActivity.this);
                FrameLayout wrap = (cv instanceof FrameLayout) ? (FrameLayout) cv : new FrameLayout(DownloadsLibraryActivity.this);
                wrap.removeAllViews();
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                flp.bottomMargin = dp(8);
                wrap.addView(card, flp);
                wrap.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return wrap;
            }
        };
        dlListView.setAdapter(dlAdapter);
        dlListView.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {}
            @Override public void onScroll(android.widget.AbsListView view, int first, int vis, int tot) {
                if (!dlLoadMoreQueued && (tot > 0 && (first + vis) >= (tot - 3) && dlVisibleLimit < dlFullRows.size())) {
                    dlLoadMoreQueued = true;
                    dlListView.post(() -> { dlLoadMoreQueued = false; loadMoreDlRows(); });
                }
            }
        });
        root.addView(dlListView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        multiActionBar = new LinearLayout(this);
        multiActionBar.setOrientation(LinearLayout.HORIZONTAL);
        multiActionBar.setGravity(Gravity.CENTER);
        multiActionBar.setPadding(0, dp(6), 0, 0);
        multiActionBar.setVisibility(View.GONE);
        String[] maNames = {"Share", "Edit", "Locker", "Bin", "Delete"};
        String[] maHex = {"#2E7D32", "#1565C0", "#6A1B9A", "#5D4037", "#C62828"};
        for (int i = 0; i < 5; i++) {
            final int actIdx = i;
            Button mb = makeBtn(maNames[i], maHex[i]);
            mb.setTextSize(11.5f);
            mb.setPadding(dp(2), dp(2), dp(2), dp(2));
            mb.setOnClickListener(v -> performMultiActionDl(actIdx));
            maBtns[i] = mb;
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i > 0) mlp.setMargins(dp(5), 0, 0, 0);
            multiActionBar.addView(mb, mlp);
        }
        root.addView(multiActionBar);

        closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> finish());
        root.addView(closeBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        setContentView(root);
        ThemeSyncManager.attachLiveThemeObserver(this, root);
        updateTabColors();
        updateModeUi();
        scanAndRender();
    
        handleOpenTabIntent(getIntent());
        handleDirectAudioIntentV96(getIntent(), true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateTabColors();
        if (listLayout != null) scanAndRender();
        if (TAB_DOWNLOADING.equals(currentTab) && !inBinMode) startLiveDlTicker();
    }

    @Override
    protected void onPause() {
        stopLiveDlTicker();
        super.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PrivateLockerActivity.REQ_DELETE_ORIG || requestCode == REQ_DL_MULTI_DEL) {
            MediaDeleteHelper.bumpChangeVersion();
            scanAndRender();
        }
    }

    @Override
    public void onBackPressed() {
        if (selectionMode) {
            exitSelectionMode();
            return;
        }
        super.onBackPressed();
    }

    private void refreshSingleDlRowVisual(String key) {
        boolean isSel = selectionMode && selectedPaths.contains(key);
        LinearLayout card = rowCardMap.get(key);
        if (card != null) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(isSel ? ThemeSyncManager.getAccentSoftBg(this) : (inBinMode ? (ThemeSyncManager.isLight(this) ? Color.parseColor("#FFF4F4") : Color.parseColor("#261B1D")) : ThemeSyncManager.cardColor(this)));
        if (!isSel && ThemeSyncManager.isLight(this)) bg.setStroke(dp(1), ThemeSyncManager.cardBorderColor(this));
            bg.setCornerRadius(dp(10));
            if (isSel) bg.setStroke(dp(2), ThemeSyncManager.getAccentColor(this));
            card.setBackground(bg);
        }
        TextView chk = rowChkMap.get(key);
        if (chk != null) {
            chk.setText(isSel ? "✓" : "");
            GradientDrawable cbg = new GradientDrawable();
            cbg.setShape(GradientDrawable.OVAL);
            cbg.setColor(isSel ? ThemeSyncManager.getAccentColor(this) : Color.TRANSPARENT);
            cbg.setStroke(dp(2), isSel ? ThemeSyncManager.getAccentColor(this) : Color.parseColor("#78909C"));
            chk.setBackground(cbg);
        }
    }

    private void toggleDlSelection(MediaItem it) {
        if (it == null) return;
        String k = it.file.getAbsolutePath();
        if (selectedPaths.contains(k)) selectedPaths.remove(k);
        else selectedPaths.add(k);
        refreshSingleDlRowVisual(k);
        updateSelectionUi();
    }

    private void toggleSelectAllDl() {
        if (currentDisplayed.isEmpty()) { exitSelectionMode(); return; }
        if (selectedPaths.size() >= currentDisplayed.size()) {
            selectedPaths.clear();
        } else {
            selectedPaths.clear();
            for (MediaItem m : currentDisplayed) selectedPaths.add(m.file.getAbsolutePath());
        }
        if (dlAdapter != null) dlAdapter.notifyDataSetChanged();
        updateSelectionUi();
    }

    private void exitSelectionMode() {
        selectionMode = false;
        selectedPaths.clear();
        updateSelectionUi();
        renderList();
    }

    private void updateSelectionUi() {
        if (headBar != null) headBar.setVisibility(selectionMode ? View.GONE : View.VISIBLE);
        if (selectionBar != null) selectionBar.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        if (multiActionBar != null) multiActionBar.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        if (closeBtn != null) closeBtn.setVisibility(selectionMode ? View.GONE : View.VISIBLE);
        if (tvSelCount != null) tvSelCount.setText(selectedPaths.size() + " selected");
        if (btnSelAll != null) {
            btnSelAll.setText(selectedPaths.size() >= currentDisplayed.size() && !currentDisplayed.isEmpty() ? "Clear All" : "Select All");
        }
        if (maBtns[0] != null) {
            if (inBinMode) {
                maBtns[0].setText("Restore");
                maBtns[0].setVisibility(View.VISIBLE);
                maBtns[1].setVisibility(View.GONE);
                maBtns[2].setVisibility(View.GONE);
                maBtns[3].setVisibility(View.GONE);
                maBtns[4].setText("Delete");
                maBtns[4].setVisibility(View.VISIBLE);
            } else {
                maBtns[0].setText("Share"); maBtns[0].setVisibility(View.VISIBLE);
                maBtns[1].setText("Edit"); maBtns[1].setVisibility(View.VISIBLE);
                maBtns[2].setText("Locker"); maBtns[2].setVisibility(View.VISIBLE);
                maBtns[3].setText("Bin"); maBtns[3].setVisibility(View.VISIBLE);
                maBtns[4].setText("Delete"); maBtns[4].setVisibility(View.VISIBLE);
            }
        }
    }

    private List<MediaItem> getSelectedDlItems() {
        List<MediaItem> res = new ArrayList<>();
        for (MediaItem it : currentDisplayed) {
            if (selectedPaths.contains(it.file.getAbsolutePath())) res.add(it);
        }
        return res;
    }

    private void performMultiActionDl(int actIdx) {
        final List<MediaItem> sel = getSelectedDlItems();
        if (sel.isEmpty()) {
            Toast.makeText(this, "Pehle kam se kam 1 file select karein", Toast.LENGTH_SHORT).show();
            return;
        }
        if (inBinMode) {
            if (actIdx == 0) {
                int okCnt = 0;
                for (MediaItem it : sel) {
                    File target = new File(it.origPath);
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    if (target.exists()) {
                        String nm = target.getName();
                        int dot = nm.lastIndexOf('.');
                        String stem = dot > 0 ? nm.substring(0, dot) : nm;
                        String ext = dot > 0 ? nm.substring(dot) : "";
                        int n = 1;
                        while (target.exists()) { target = new File(parent, stem + "_restored" + n + ext); n++; }
                    }
                    if (moveFileSafe(it.file, target)) {
                        getSharedPreferences(PREF_BIN, MODE_PRIVATE).edit().remove(it.file.getName()).apply();
                        MediaScannerConnection.scanFile(this, new String[]{target.getAbsolutePath()}, null, null);
                        okCnt++;
                    }
                }
                exitSelectionMode();
                Toast.makeText(this, okCnt + " file(s) restore ho gayi!", Toast.LENGTH_SHORT).show();
                scanAndRender();
            } else if (actIdx == 4) {
                ModernDialogSheet.showConfirm(
                    this,
                    "Delete " + sel.size() + " file(s) forever?",
                    "Yeh selected files Recycle Bin se hamesha ke liye delete ho jayengi.",
                    "Delete Forever",
                    true,
                    () -> {
                        int del = 0;
                        SharedPreferences.Editor ed = getSharedPreferences(PREF_BIN, MODE_PRIVATE).edit();
                        for (MediaItem it : sel) {
                            if (it.file.delete() || !it.file.exists()) {
                                ed.remove(it.file.getName());
                                del++;
                            }
                        }
                        ed.apply();
                        exitSelectionMode();
                        Toast.makeText(this, del + " file(s) permanently delete ho gayi!", Toast.LENGTH_SHORT).show();
                        scanAndRender();
                    }
                );
            }
            return;
        }

        if (actIdx == 0) {
            // Share multiple
            if (sel.size() == 1) { exitSelectionMode(); shareItem(sel.get(0)); return; }
            final ArrayList<Uri> uris = new ArrayList<>();
            final List<File> missingScan = new ArrayList<>();
            for (MediaItem it : sel) {
                Uri u = queryMediaStoreUri(it.file);
                if (u != null) uris.add(u);
                else missingScan.add(it.file);
            }
            Runnable launchShare = () -> {
                if (uris.isEmpty()) { Toast.makeText(this, "Share URI nahi mila", Toast.LENGTH_SHORT).show(); return; }
                try {
                    Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
                    i.setType("*/*");
                    i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, "Share " + uris.size() + " Files"));
                } catch (Throwable t) {
                    Toast.makeText(this, "Share error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                }
            };
            exitSelectionMode();
            if (missingScan.isEmpty()) {
                launchShare.run();
            } else {
                String[] paths = new String[missingScan.size()];
                for (int k = 0; k < missingScan.size(); k++) paths[k] = missingScan.get(k).getAbsolutePath();
                final int[] rem = {paths.length};
                MediaScannerConnection.scanFile(this, paths, null, (p, u) -> mainHandler.post(() -> {
                    if (u != null) uris.add(u);
                    else { Uri q = queryMediaStoreUri(new File(p)); if (q != null) uris.add(q); }
                    if (--rem[0] <= 0) launchShare.run();
                }));
            }
        } else if (actIdx == 1) {
            // Edit / Rename
            if (sel.size() == 1) {
                MediaItem one = sel.get(0);
                exitSelectionMode();
                renameItem(one);
            } else {
                ModernDialogSheet.showInput(
                    this,
                    "Batch Rename (" + sel.size() + " files)",
                    "Sabhi selected files ko ek common prefix se rename karein",
                    "",
                    "Batch prefix dalein (jaise Trip_)",
                    "Rename All",
                    rawText -> {
                        String pref = rawText.trim().replaceAll("[^a-zA-Z0-9_ .-]", "");
                        if (pref.isEmpty()) return;
                        int okCnt = 0;
                        int idx = 1;
                        for (MediaItem it : sel) {
                            int dot = it.name.lastIndexOf('.');
                            String ext = dot > 0 ? it.name.substring(dot) : "";
                            File dst = new File(it.file.getParentFile(), pref + "_" + idx + ext);
                            while (dst.exists()) { idx++; dst = new File(it.file.getParentFile(), pref + "_" + idx + ext); }
                            if (it.file.renameTo(dst)) {
                                MediaScannerConnection.scanFile(this, new String[]{it.file.getAbsolutePath(), dst.getAbsolutePath()}, null, null);
                                okCnt++;
                            }
                            idx++;
                        }
                        exitSelectionMode();
                        Toast.makeText(this, okCnt + " file(s) rename ho gayi!", Toast.LENGTH_SHORT).show();
                        scanAndRender();
                    }
                );
            }
        } else if (actIdx == 2) {
            // Move selected to Private Locker
            PrivateLockerActivity.verifyPinAndRun(this, sel.size() + " File(s) Lock Karne Ke Liye PIN Dalein", () -> {
                int moved = 0;
                for (MediaItem it : sel) {
                    if (PrivateLockerActivity.moveFileToLocker(this, it.file, it.name, it.origPath, it.type, it.mime)) {
                        moved++;
                    }
                }
                exitSelectionMode();
                clearLockedCaches();
                Toast.makeText(this, moved + " file(s) Private Locker mein lock ho gayi!", Toast.LENGTH_SHORT).show();
                scanAndRender();
            });
        } else if (actIdx == 3) {
            // Move selected to Recycle Bin
            ModernDialogSheet.showConfirm(
                this,
                sel.size() + " file(s) Recycle Bin mein bhejein?",
                "Aap inhe Recycle Bin se kabhi bhi wapis Restore kar sakte hain.",
                "Move to Bin",
                false,
                () -> {
                    File bin = getBinDir();
                    SharedPreferences.Editor ed = getSharedPreferences(PREF_BIN, MODE_PRIVATE).edit();
                    int moved = 0;
                    for (MediaItem it : sel) {
                        String binName = (System.currentTimeMillis() + moved) + "__" + it.name;
                        File dst = new File(bin, binName);
                        if (moveFileSafe(it.file, dst)) {
                            try {
                                JSONObject meta = new JSONObject();
                                meta.put("origName", it.name);
                                meta.put("origPath", it.origPath);
                                meta.put("origFolder", it.folderTag);
                                meta.put("type", it.type);
                                meta.put("mime", it.mime);
                                meta.put("deletedAt", System.currentTimeMillis());
                                ed.putString(binName, meta.toString());
                            } catch (Throwable ignored) {}
                            Uri oldUri = queryMediaStoreUri(it.file);
                            if (oldUri != null) { try { getContentResolver().delete(oldUri, null, null); } catch (Throwable ignored) {} }
                            MediaScannerConnection.scanFile(this, new String[]{it.file.getAbsolutePath()}, null, null);
                            moved++;
                        }
                    }
                    ed.apply();
                    exitSelectionMode();
                    Toast.makeText(this, moved + " file(s) Recycle Bin mein move ho gayi!", Toast.LENGTH_SHORT).show();
                    scanAndRender();
                }
            );
        } else if (actIdx == 4) {
            // Permanent Delete selected
            ModernDialogSheet.showConfirm(
                this,
                "Permanent Delete " + sel.size() + " file(s)?",
                "Yeh selected files Gallery, VLC aur My Downloads sab jagah se hamesha ke liye delete ho jayengi.",
                "Delete Forever",
                true,
                () -> {
                    List<File> toDel = new ArrayList<>(sel.size());
                    for (MediaItem it : sel) toDel.add(it.file);
                    exitSelectionMode();
                    MediaDeleteHelper.Result r = MediaDeleteHelper.deleteFilesPermanently(this, toDel, REQ_DL_MULTI_DEL);
                    if (r.awaitingSystemConfirm) return;
                    Toast.makeText(this, r.deletedCount + " file(s) sab jagah se delete ho gayi!", Toast.LENGTH_SHORT).show();
                    scanAndRender();
                }
            );
        }
    }

    @Override
    protected void onDestroy() {
        stopLiveDlTicker();
        try { thumbPool.shutdownNow(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private void updateModeUi() {
        titleTv.setText(inBinMode ? "Recycle Bin" : (TAB_DOWNLOADING.equals(currentTab) ? "Downloading" : "My Downloads"));
        View tv = (tabsScroll != null) ? tabsScroll : tabsRow;
        if (tv != null) tv.setVisibility(inBinMode ? View.GONE : View.VISIBLE);
        binBar.setVisibility(inBinMode ? View.VISIBLE : View.GONE);
        if (inBinMode || !TAB_DOWNLOADING.equals(currentTab)) stopLiveDlTicker();
    }

    private void addTab(LinearLayout row, Button b, boolean leftMargin) {
        b.setSingleLine(true);
        b.setMaxLines(1);
        b.setEllipsize(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        if (leftMargin) lp.setMargins(dp(6), 0, 0, 0);
        row.addView(b, lp);
    }

    private Button makeTabBtn(String label, final String tabKey) {
        Button b = makeBtn(label, "#1C2331");
        b.setTextSize(12);
        b.setPadding(dp(2), dp(2), dp(2), dp(2));
        b.setOnClickListener(v -> {
            if (selectionMode) exitSelectionMode();
            currentTab = tabKey;
            updateModeUi();
            updateTabColors();
            renderList();
            if (TAB_DOWNLOADING.equals(tabKey) && !inBinMode) startLiveDlTicker();
            else stopLiveDlTicker();
        });
        return b;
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

    private void setBtnColor(Button b, String hex) {
        if (b == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(hex));
        gd.setCornerRadius(dp(8));
        b.setBackground(gd);
    }

    private void updateTabColors() {
        boolean light = ThemeSyncManager.isLight(this);
        int acc = ThemeSyncManager.getAccentColor(this);
        int inactiveBg = light ? Color.parseColor("#FFFFFF") : Color.parseColor("#161B26");
        int inactiveBrd = light ? Color.parseColor("#CBD5E1") : Color.parseColor("#2A3548");
        int inactiveTxt = light ? Color.parseColor("#0F172A") : Color.parseColor("#CBD5E1");
        Button[] btns = new Button[]{btnDownloading, btnAll, btnVid, btnAud, btnPho, btnPdf};
        String[] keys = new String[]{TAB_DOWNLOADING, TAB_ALL, TAB_VIDEO, TAB_AUDIO, TAB_PHOTO, TAB_PDF};
        for (int i = 0; i < btns.length; i++) {
            Button b = btns[i];
            if (b == null) continue;
            boolean active = keys[i].equals(currentTab);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(dp(11));
            if (active) {
                gd.setColor(acc);
                b.setTextColor(Color.WHITE);
            } else {
                gd.setColor(inactiveBg);
                gd.setStroke(dp(1), inactiveBrd);
                b.setTextColor(inactiveTxt);
            }
            b.setBackground(gd);
        }
    }

    private String[] classifyName(String name) {
        String low = name.toLowerCase(Locale.US);
        if (low.endsWith(".mp4") || low.endsWith(".mkv") || low.endsWith(".webm") || low.endsWith(".mov")) {
            return new String[]{TAB_VIDEO, "video/mp4"};
        } else if (low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".opus") || low.endsWith(".wav") || low.endsWith(".aac")) {
            return new String[]{TAB_AUDIO, low.endsWith(".mp3") ? "audio/mpeg" : "audio/*"};
        } else if (low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp")) {
            return new String[]{TAB_PHOTO, "image/*"};
        } else if (low.endsWith(".pdf")) {
            return new String[]{TAB_PDF, "application/pdf"};
        }
        return null;
    }

    private void scanAndRender() {
        allItems.clear();
        binItems.clear();
        java.util.Set<String> lockedKeys = PrivateLockerActivity.getLockedKeysSnapshot(this);
        java.util.Set<String> lockedNames = PrivateLockerActivity.getLockedFileNamesSnapshot(this);
        File base = getBaseDir();
        if (base.exists() && base.isDirectory()) {
            collectFiles(base, lockedKeys, lockedNames);
        }
        scanBinFiles();
        applyCurrentSort();
        updateStorageMeterUi();
        Collections.sort(binItems, (a, b) -> Long.compare(b.modified, a.modified));

        binToggleBtn.setText(inBinMode ? "Downloads" : ("Bin (" + binItems.size() + ")"));
        setBtnColor(binToggleBtn, inBinMode ? "#1976D2" : (binItems.isEmpty() ? "#37474F" : "#8D2B24"));
        renderList();
    }

    private static boolean isCorruptVideoStub(File f) {
        if (f == null || !f.isFile() || f.length() >= 120L * 1024L) return false;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(f.getAbsolutePath());
            String ds = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            String ws = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String hs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            long dur = ds != null ? Long.parseLong(ds.trim()) : 0L;
            int vw = ws != null ? Integer.parseInt(ws.trim()) : 0;
            int vh = hs != null ? Integer.parseInt(hs.trim()) : 0;
            return dur <= 0L && vw <= 0 && vh <= 0;
        } catch (Throwable ignored) {
            return true;
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    private void collectFiles(File dir, java.util.Set<String> lockedKeys) {
        collectFiles(dir, lockedKeys, PrivateLockerActivity.getLockedFileNamesSnapshot(this));
    }

    private void collectFiles(File dir, java.util.Set<String> lockedKeys, java.util.Set<String> lockedNames) {
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f == null || f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                String dn = f.getName();
                if (".RecycleBin".equalsIgnoreCase(dn) || ".locker".equalsIgnoreCase(dn) || "vault_secure".equalsIgnoreCase(dn)) continue;
                if (new File(f, ".nomedia").exists()) continue;
                collectFiles(f, lockedKeys, lockedNames);
            } else if (f.isFile() && f.length() > 0) {
                if (PrivateLockerActivity.matchesLockedKeys(lockedKeys, f, true)) {
                    try { f.delete(); } catch (Throwable ignored) {}
                    try { MediaDeleteHelper.cleanStaleMediaStoreEntry(this, f); } catch (Throwable ignored) {}
                    continue;
                }
                if (PrivateLockerActivity.isFileHiddenByLocker(lockedKeys, lockedNames, f)) continue;
                String low = f.getName().toLowerCase(Locale.US);
                if (low.endsWith(".part") || low.endsWith(".tmp") || low.endsWith(".ytdl") || low.contains(".trashed") || low.contains(".pending")) continue;
                String[] cls = classifyName(f.getName());
                if (cls != null) {
                    if (TAB_VIDEO.equals(cls[0]) && isCorruptVideoStub(f)) continue;
                    String fTag = f.getParentFile() != null ? f.getParentFile().getName() : "MyTube";
                    allItems.add(new MediaItem(f, cls[0], cls[1], f.getName(), f.getAbsolutePath(), fTag, f.lastModified()));
                }
            }
        }
    }

    private void scanBinFiles() {
        File bin = getBinDir();
        File[] list = bin.listFiles();
        if (list == null) return;
        java.util.Set<String> lockedKeysBin = PrivateLockerActivity.getLockedKeysSnapshot(this);
        java.util.Set<String> lockedNamesBin = PrivateLockerActivity.getLockedFileNamesSnapshot(this);
        SharedPreferences sp = getSharedPreferences(PREF_BIN, MODE_PRIVATE);
        SharedPreferences.Editor binEd = null;
        for (File f : list) {
            if (f == null || !f.isFile() || f.getName().startsWith(".")) continue;
            String rawJson = sp.getString(f.getName(), null);
            String dispName = f.getName();
            int sep = dispName.indexOf("__");
            if (sep > 0 && sep + 2 < dispName.length()) dispName = dispName.substring(sep + 2);
            String origPath = new File(getBaseDir(), dispName).getAbsolutePath();
            String fTag = "MyTube";
            long delTs = f.lastModified();
            String[] cls = classifyName(dispName);
            String type = cls != null ? cls[0] : TAB_VIDEO;
            String mime = cls != null ? cls[1] : "*/*";

            if (rawJson != null) {
                try {
                    JSONObject o = new JSONObject(rawJson);
                    dispName = o.optString("origName", dispName);
                    origPath = o.optString("origPath", origPath);
                    fTag = o.optString("origFolder", fTag);
                    type = o.optString("type", type);
                    mime = o.optString("mime", mime);
                    delTs = o.optLong("deletedAt", delTs);
                } catch (Throwable ignored) {}
            }
            String dispLow = dispName != null ? dispName.trim().toLowerCase(Locale.US) : "";
            File origFCheck = new File(origPath);
            if ((!dispLow.isEmpty() && lockedNamesBin.contains(dispLow))
                || PrivateLockerActivity.matchesLockedKeys(lockedKeysBin, origFCheck, true)
                || PrivateLockerActivity.isFileHiddenByLocker(lockedKeysBin, lockedNamesBin, origFCheck)) {
                try { f.delete(); } catch (Throwable ignored) {}
                if (binEd == null) binEd = sp.edit();
                binEd.remove(f.getName());
                continue;
            }
            binItems.add(new MediaItem(f, type, mime, dispName, origPath, "From " + fTag, delTs));
        }
        if (binEd != null) { try { binEd.apply(); } catch (Throwable ignored) {} }
    }

    private static class SlimDlProgressBar extends View {
        private float frac = 0f;
        private final android.graphics.Paint pTrack = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pFill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rTmp = new android.graphics.RectF();
        private final float d;

        SlimDlProgressBar(android.content.Context ctx, int fillCol) {
            super(ctx);
            d = ctx.getResources().getDisplayMetrics().density;
            boolean light = ThemeSyncManager.isLight(ctx);
            pTrack.setColor(light ? Color.parseColor("#DCE3EE") : Color.parseColor("#253045"));
            pFill.setColor(fillCol);
        }

        void setPercent(int pct) {
            frac = Math.max(0.03f, Math.min(1f, pct / 100f));
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float barH = Math.min(h, 5.5f * d);
            float top = (h - barH) * 0.5f;
            float rad = barH * 0.5f;
            rTmp.set(0f, top, w, top + barH);
            c.drawRoundRect(rTmp, rad, rad, pTrack);
            float fw = Math.max(barH, w * frac);
            rTmp.set(0f, top, Math.min(w, fw), top + barH);
            c.drawRoundRect(rTmp, rad, rad, pFill);
        }
    }

    private final Runnable liveDlTickerRunnable = new Runnable() {
        @Override public void run() {
            if (!liveDlTickerOn || isFinishing() || inBinMode || !TAB_DOWNLOADING.equals(currentTab)) {
                liveDlTickerOn = false;
                return;
            }
            refreshActiveDlContainer();
            mainHandler.postDelayed(this, 700L);
        }
    };

    private void startLiveDlTicker() {
        if (liveDlTickerOn) return;
        liveDlTickerOn = true;
        mainHandler.removeCallbacks(liveDlTickerRunnable);
        mainHandler.postDelayed(liveDlTickerRunnable, 700L);
    }

    private void stopLiveDlTicker() {
        liveDlTickerOn = false;
        mainHandler.removeCallbacks(liveDlTickerRunnable);
    }

    private void handleOpenTabIntent(Intent it) {
        if (it == null) return;
        try {
            String tab = it.getStringExtra("open_tab");
            String act = it.getAction();
            String dataS = it.getDataString();
            boolean wantDl = "downloading".equalsIgnoreCase(tab)
                || DownloadKeepAliveService.ACTION_OPEN_DOWNLOADING_TAB.equals(act)
                || (dataS != null && dataS.startsWith("mytube://downloading"));
            if (wantDl) {
                it.removeExtra("open_tab");
                inBinMode = false;
                if (selectionMode) exitSelectionMode();
                currentTab = TAB_DOWNLOADING;
                updateModeUi();
                updateTabColors();
                if (listLayout != null) scanAndRender();
                startLiveDlTicker();
                if (tabsScroll != null) tabsScroll.post(() -> tabsScroll.fullScroll(View.FOCUS_LEFT));
            }
        } catch (Throwable ignored) {}
    }

    private void refreshActiveDlContainer() {
        if (activeDlContainer == null || isFinishing()) return;
        java.util.List<JSONObject> activeList = new ArrayList<>();
        try {
            JSONArray a1 = new JSONArray(YMusicDownloadSheet.getActiveJobsJson());
            for (int i = 0; i < a1.length(); i++) {
                JSONObject o = a1.optJSONObject(i);
                if (o != null) activeList.add(o);
            }
        } catch (Throwable ignored) {}
        try {
            JSONArray a2 = new JSONArray(DownloadKeepAliveService.getActiveJobsJson());
            for (int i = 0; i < a2.length(); i++) {
                JSONObject o = a2.optJSONObject(i);
                if (o != null) activeList.add(o);
            }
        } catch (Throwable ignored) {}

        int curCnt = activeList.size();
        if (lastActiveDlCount > 0 && curCnt < lastActiveDlCount) {
            lastActiveDlCount = curCnt;
            scanAndRender();
            return;
        }
        lastActiveDlCount = curCnt;

        activeDlContainer.removeAllViews();
        final int cardCol = ThemeSyncManager.cardColor(this);
        final int borderCol = ThemeSyncManager.cardBorderColor(this);
        final int priCol = ThemeSyncManager.textPrimary(this);
        final int secCol = ThemeSyncManager.textSecondary(this);
        final int accCol = ThemeSyncManager.getAccentColor(this);
        final String accHex = ThemeSyncManager.getAccentHex(this);

        if (activeList.isEmpty()) {
            LinearLayout emptyCard = new LinearLayout(this);
            emptyCard.setOrientation(LinearLayout.VERTICAL);
            emptyCard.setPadding(dp(14), dp(14), dp(14), dp(14));
            GradientDrawable ebg = new GradientDrawable();
            ebg.setColor(cardCol);
            ebg.setCornerRadius(dp(12));
            ebg.setStroke(dp(1), borderCol);
            emptyCard.setBackground(ebg);
            TextView etv = new TextView(this);
            etv.setText("Abhi koi download chalu nahi hai — neeche aapki saari downloaded files hain.");
            etv.setTextColor(secCol);
            etv.setTextSize(12.5f);
            etv.setGravity(Gravity.CENTER);
            emptyCard.addView(etv);
            activeDlContainer.addView(emptyCard);
            return;
        }

        for (final JSONObject jo : activeList) {
            final String src = jo.optString("source", "ym");
            final String key = jo.optString("id", "");
            final int port = jo.optInt("port", 0);
            final int nid = jo.optInt("nid", 0);
            final int jobIdInt = jo.optInt("jobId", 0);
            final String title = jo.optString("title", "Downloading...");
            final String status = jo.optString("status", "Downloading...");
            final int pct = Math.max(0, Math.min(100, jo.optInt("pct", 0)));
            final boolean paused = jo.optBoolean("paused", false);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable cbg = new GradientDrawable();
            cbg.setColor(cardCol);
            cbg.setCornerRadius(dp(12));
            cbg.setStroke(dp(1), paused ? borderCol : accCol);
            card.setBackground(cbg);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView tvTitle = new TextView(this);
            tvTitle.setText(title);
            tvTitle.setTextColor(priCol);
            tvTitle.setTextSize(13f);
            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
            tvTitle.setMaxLines(1);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvPct = new TextView(this);
            tvPct.setText(paused ? "PAUSED" : (pct + "%"));
            tvPct.setTextColor(paused ? secCol : accCol);
            tvPct.setTextSize(11.5f);
            tvPct.setTypeface(null, android.graphics.Typeface.BOLD);
            tvPct.setPadding(dp(8), 0, 0, 0);
            top.addView(tvPct);
            card.addView(top);

            SlimDlProgressBar bar = new SlimDlProgressBar(this, paused ? Color.parseColor("#64748B") : accCol);
            bar.setPercent(pct);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
            blp.setMargins(0, dp(6), 0, dp(5));
            card.addView(bar, blp);

            LinearLayout bot = new LinearLayout(this);
            bot.setOrientation(LinearLayout.HORIZONTAL);
            bot.setGravity(Gravity.CENTER_VERTICAL);
            TextView tvSt = new TextView(this);
            tvSt.setText(status);
            tvSt.setTextColor(secCol);
            tvSt.setTextSize(11f);
            tvSt.setMaxLines(1);
            tvSt.setEllipsize(TextUtils.TruncateAt.END);
            bot.addView(tvSt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button bPause = makeBtn(paused ? "Resume" : "Pause", paused ? "#2E7D32" : accHex);
            bPause.setTextSize(11f);
            bPause.setPadding(dp(10), 0, dp(10), 0);
            bPause.setOnClickListener(v -> {
                if ("ym".equals(src)) {
                    YMusicDownloadSheet.togglePauseBridgeJob(this, port, key, nid);
                } else if (jobIdInt > 0) {
                    ShareBridge.togglePauseJob(jobIdInt);
                }
                mainHandler.postDelayed(this::refreshActiveDlContainer, 150L);
            });
            bot.addView(bPause, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));

            Button bCancel = makeBtn("Cancel", "#C62828");
            bCancel.setTextSize(11f);
            bCancel.setPadding(dp(10), 0, dp(10), 0);
            bCancel.setOnClickListener(v -> {
                if ("ym".equals(src)) {
                    YMusicDownloadSheet.cancelBridgeJob(this, port, key, nid);
                } else if (jobIdInt > 0) {
                    ShareBridge.requestCancelJob(jobIdInt);
                    DownloadKeepAliveService.cancelJobNotif(this, jobIdInt);
                }
                mainHandler.postDelayed(this::refreshActiveDlContainer, 150L);
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
            clp.setMargins(dp(6), 0, 0, 0);
            bot.addView(bCancel, clp);
            card.addView(bot);

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(0, 0, 0, dp(7));
            activeDlContainer.addView(card, cardLp);
        }
    }

    private void loadMoreDlRows() {
        if (dlVisibleLimit >= dlFullRows.size()) {
            if (dlFooterBtn != null) dlFooterBtn.setVisibility(View.GONE);
            return;
        }
        dlVisibleLimit = Math.min(dlFullRows.size(), dlVisibleLimit + DL_PAGE_SIZE);
        refreshDlPageSlice();
    }

    private void refreshDlPageSlice() {
        dlRows.clear();
        int end = Math.min(dlFullRows.size(), dlVisibleLimit);
        for (int i = 0; i < end; i++) dlRows.add(dlFullRows.get(i));
        if (dlFooterBtn != null) {
            int rem = dlFullRows.size() - end;
            if (rem > 0) {
                dlFooterBtn.setText("Aur " + Math.min(DL_PAGE_SIZE, rem) + " files dikhao (" + rem + " baki)");
                dlFooterBtn.setVisibility(View.VISIBLE);
            } else {
                dlFooterBtn.setVisibility(View.GONE);
            }
        }
        if (dlAdapter != null) dlAdapter.notifyDataSetChanged();
    }

    private void renderList() {
        long _t0 = android.os.SystemClock.elapsedRealtime();
        if (dlHeaderBox != null) dlHeaderBox.removeAllViews();
        rowCardMap.clear();
        rowChkMap.clear();
        currentDisplayed.clear();
        dlFullRows.clear();

        String stateKey = (inBinMode ? "bin" : currentTab) + "|" + (searchQuery == null ? "" : searchQuery);
        boolean resetPage = !stateKey.equals(dlLastStateKey);
        if (resetPage) {
            dlLastStateKey = stateKey;
            dlVisibleLimit = DL_PAGE_SIZE;
        }

        if (inBinMode) {
            currentDisplayed.addAll(binItems);
            dlFullRows.addAll(binItems);
            if (binItems.isEmpty()) {
                if (selectionMode) exitSelectionMode();
                infoTxt.setText("Recycle Bin khali hai.");
                TextView empty = new TextView(this);
                empty.setText("Delete ki gayi files yahan safe rehti hain — jab chahein Restore kar sakte hain.");
                empty.setTextColor(Color.parseColor("#78909C"));
                empty.setTextSize(13);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(16), dp(48), dp(16), dp(16));
                if (dlHeaderBox != null) dlHeaderBox.addView(empty);
                refreshDlPageSlice();
                return;
            }
            infoTxt.setText("Recycle Bin mein " + binItems.size() + " files hain — tap ya long-press karein");
            refreshDlPageSlice();
            if (resetPage && dlListView != null) dlListView.setSelection(0);
            updateSelectionUi();
            MyTubeLogger.recordLatency(this, "dl_render", android.os.SystemClock.elapsedRealtime() - _t0);
            return;
        }

        if (TAB_DOWNLOADING.equals(currentTab) && dlHeaderBox != null) {
            TextView hAct = new TextView(this);
            hAct.setText("ACTIVE DOWNLOADS");
            hAct.setTextColor(ThemeSyncManager.getAccentColor(this));
            hAct.setTextSize(11f);
            hAct.setTypeface(null, android.graphics.Typeface.BOLD);
            hAct.setPadding(dp(2), dp(2), 0, dp(6));
            dlHeaderBox.addView(hAct);

            activeDlContainer = new LinearLayout(this);
            activeDlContainer.setOrientation(LinearLayout.VERTICAL);
            dlHeaderBox.addView(activeDlContainer);
            refreshActiveDlContainer();

            TextView hDone = new TextView(this);
            hDone.setText("DOWNLOADED FILES (" + allItems.size() + ")");
            hDone.setTextColor(ThemeSyncManager.textSecondary(this));
            hDone.setTextSize(11f);
            hDone.setTypeface(null, android.graphics.Typeface.BOLD);
            hDone.setPadding(dp(2), dp(12), 0, dp(6));
            dlHeaderBox.addView(hDone);
            ThemeSyncManager.rethemeTextTree(dlHeaderBox, DownloadsLibraryActivity.this);
        } else {
            activeDlContainer = null;
        }

        List<MediaItem> filtered = new ArrayList<>();
        for (MediaItem it : allItems) {
            if (TAB_ALL.equals(currentTab) || TAB_DOWNLOADING.equals(currentTab) || currentTab.equals(it.type)) {
                filtered.add(it);
            }
        }
        if (searchQuery != null && !searchQuery.isEmpty()) {
            String qLow = searchQuery.toLowerCase(Locale.US);
            List<MediaItem> qMatched = new ArrayList<>();
            for (MediaItem qit : filtered) {
                if ((qit.name != null && qit.name.toLowerCase(Locale.US).contains(qLow))
                    || (qit.folderTag != null && qit.folderTag.toLowerCase(Locale.US).contains(qLow))) {
                    qMatched.add(qit);
                }
            }
            filtered = qMatched;
        }
        currentDisplayed.addAll(filtered);
        dlFullRows.addAll(filtered);

        if (filtered.isEmpty()) {
            if (selectionMode) exitSelectionMode();
            infoTxt.setText(TAB_DOWNLOADING.equals(currentTab) ? "Live downloads upar aur saved files neeche dikhti hain." : "Is category mein abhi koi downloaded file nahi hai.");
            TextView empty = new TextView(this);
            empty.setText("Download/MyTube mein files aate hi yahan dikhengi.");
            empty.setTextColor(Color.parseColor("#78909C"));
            empty.setTextSize(13);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(48), dp(16), dp(16));
            if (dlHeaderBox != null) dlHeaderBox.addView(empty);
            refreshDlPageSlice();
            return;
        }

        infoTxt.setText("Total " + filtered.size() + " files mili — multi-select ke liye 'Select' ya long-press karein");
        refreshDlPageSlice();
        if (resetPage && dlListView != null) dlListView.setSelection(0);
        updateSelectionUi();
        MyTubeLogger.recordLatency(this, "dl_render", android.os.SystemClock.elapsedRealtime() - _t0);
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1048576) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
    }

    private String formatTime(int ms) {
        int sec = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    private LinearLayout buildItemRow(final MediaItem it, final boolean isBinItem) {
        final String key = it.file.getAbsolutePath();
        final boolean isSel = selectionMode && selectedPaths.contains(key);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isSel ? ThemeSyncManager.getAccentSoftBg(this) : (isBinItem ? (ThemeSyncManager.isLight(this) ? Color.parseColor("#FFF4F4") : Color.parseColor("#261B1D")) : ThemeSyncManager.cardColor(this)));
        if (!isSel && ThemeSyncManager.isLight(this)) bg.setStroke(dp(1), ThemeSyncManager.cardBorderColor(this));
        bg.setCornerRadius(dp(10));
        if (isSel) bg.setStroke(dp(2), ThemeSyncManager.getAccentColor(this));
        card.setBackground(bg);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cp.setMargins(0, 0, 0, dp(8));
        card.setLayoutParams(cp);

        if (selectionMode) {
            TextView chk = new TextView(this);
            chk.setText(isSel ? "✓" : "");
            chk.setTextColor(Color.WHITE);
            chk.setTextSize(13);
            chk.setTypeface(null, android.graphics.Typeface.BOLD);
            chk.setGravity(Gravity.CENTER);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setShape(GradientDrawable.OVAL);
            cbg.setColor(isSel ? ThemeSyncManager.getAccentColor(this) : Color.TRANSPARENT);
            cbg.setStroke(dp(2), isSel ? ThemeSyncManager.getAccentColor(this) : Color.parseColor("#78909C"));
            chk.setBackground(cbg);
            LinearLayout.LayoutParams cklp = new LinearLayout.LayoutParams(dp(24), dp(24));
            cklp.setMargins(0, 0, dp(8), 0);
            card.addView(chk, cklp);
            rowChkMap.put(key, chk);
        }
        rowCardMap.put(key, card);

        FrameLayout thumbBox = new FrameLayout(this);
        GradientDrawable tbg = new GradientDrawable();
        String badgeHex = TAB_VIDEO.equals(it.type) ? "#1565C0"
            : (TAB_AUDIO.equals(it.type) ? "#2E7D32"
            : (TAB_PHOTO.equals(it.type) ? "#6A1B9A" : "#B71C1C"));
        tbg.setColor(Color.parseColor(badgeHex));
        tbg.setCornerRadius(dp(8));
        thumbBox.setBackground(tbg);

        TextView iconTxt = new TextView(this);
        iconTxt.setText(TAB_VIDEO.equals(it.type) ? "▶"
            : (TAB_AUDIO.equals(it.type) ? "♪"
            : (TAB_PHOTO.equals(it.type) ? "IMG" : "PDF")));
        iconTxt.setTextColor(Color.WHITE);
        iconTxt.setTextSize(TAB_VIDEO.equals(it.type) || TAB_AUDIO.equals(it.type) ? 20 : 12);
        iconTxt.setGravity(Gravity.CENTER);
        thumbBox.addView(iconTxt, new FrameLayout.LayoutParams(dp(58), dp(58)));

        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbBox.addView(iv, new FrameLayout.LayoutParams(dp(58), dp(58)));
        card.addView(thumbBox, new LinearLayout.LayoutParams(dp(58), dp(58)));

        if (!TAB_PDF.equals(it.type)) {
            final String tKey = it.file.getAbsolutePath() + "_" + it.modified;
            Bitmap cached = DL_THUMB_CACHE.get(tKey);
            if (cached != null && !cached.isRecycled()) {
                iv.setImageBitmap(cached);
            } else {
                iv.setTag(tKey);
                thumbPool.execute(() -> {
                    Bitmap bmp = decodeThumb(it, 180);
                    if (bmp != null) {
                        DL_THUMB_CACHE.put(tKey, bmp);
                        if (!isFinishing()) {
                            mainHandler.post(() -> {
                                if (!isFinishing() && tKey.equals(iv.getTag())) iv.setImageBitmap(bmp);
                            });
                        }
                    }
                });
            }
        }

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setPadding(dp(10), 0, dp(6), 0);

        TextView nameTv = new TextView(this);
        nameTv.setText(it.name);
        nameTv.setTextColor(ThemeSyncManager.textPrimary(this));
        nameTv.setTextSize(13);
        nameTv.setMaxLines(2);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(nameTv);

        String dt = new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date(it.modified));
        TextView metaTv = new TextView(this);
        metaTv.setText(it.folderTag + " • " + formatSize(it.size) + " • " + dt);
        metaTv.setTextColor(ThemeSyncManager.textSecondary(this));
        metaTv.setTextSize(11);
        metaTv.setPadding(0, dp(3), 0, 0);
        infoCol.addView(metaTv);

        card.addView(infoCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        card.setClickable(true);
        card.setLongClickable(true);
        if (selectionMode) {
            card.setOnClickListener(v -> toggleDlSelection(it));
            card.setOnLongClickListener(v -> { toggleDlSelection(it); return true; });
        } else if (isBinItem) {
            Button restoreBtn = makeBtn("Restore", "#2E7D32");
            restoreBtn.setTextSize(11);
            restoreBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
            restoreBtn.setOnClickListener(v -> restoreFromBin(it));
            card.addView(restoreBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
            card.setOnClickListener(v -> showBinItemActions(it));
            card.setOnLongClickListener(v -> {
                selectionMode = true;
                selectedPaths.add(key);
                renderList();
                return true;
            });
        } else {
            Button moreBtn = makeBtn("⋮", "#263238");
            moreBtn.setTextSize(16);
            moreBtn.setOnClickListener(v -> showItemActions(it));
            card.addView(moreBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
            card.setOnClickListener(v -> openItem(it));
            card.setOnLongClickListener(v -> {
                selectionMode = true;
                selectedPaths.add(key);
                renderList();
                return true;
            });
        }
        return card;
    }

    private Bitmap decodeThumb(MediaItem it, int maxSide) {
        if (TAB_VIDEO.equals(it.type)) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(it.file.getAbsolutePath());
                Bitmap f = mmr.getFrameAtTime(1000000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (f == null) f = mmr.getFrameAtTime(-1L);
                return scaleBitmap(f, maxSide);
            } catch (Throwable ignored) { return null; }
            finally { try { mmr.release(); } catch (Throwable ignored) {} }
        } else if (TAB_AUDIO.equals(it.type)) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(it.file.getAbsolutePath());
                byte[] art = mmr.getEmbeddedPicture();
                if (art != null && art.length > 0) {
                    Bitmap b = BitmapFactory.decodeByteArray(art, 0, art.length);
                    return scaleBitmap(b, maxSide);
                }
                return null;
            } catch (Throwable ignored) { return null; }
            finally { try { mmr.release(); } catch (Throwable ignored) {} }
        } else if (TAB_PHOTO.equals(it.type)) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(it.file.getAbsolutePath(), o);
                int sample = 1;
                while ((o.outWidth / sample) > maxSide * 2 || (o.outHeight / sample) > maxSide * 2) sample *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                return BitmapFactory.decodeFile(it.file.getAbsolutePath(), o2);
            } catch (Throwable ignored) { return null; }
        }
        return null;
    }

    private Bitmap scaleBitmap(Bitmap src, int maxSide) {
        if (src == null) return null;
        if (src.getWidth() <= maxSide && src.getHeight() <= maxSide) return src;
        float sc = Math.min((float) maxSide / src.getWidth(), (float) maxSide / src.getHeight());
        Bitmap scaled = Bitmap.createScaledBitmap(
            src,
            Math.max(1, Math.round(src.getWidth() * sc)),
            Math.max(1, Math.round(src.getHeight() * sc)),
            true
        );
        if (scaled != src) src.recycle();
        return scaled;
    }

    private void openItem(final MediaItem it) {
        if (TAB_VIDEO.equals(it.type)) {
            showVideoPlayer(it);
        } else if (TAB_AUDIO.equals(it.type)) {
            showAudioPlayer(it);
        } else if (TAB_PHOTO.equals(it.type)) {
            showPhotoViewer(it);
        } else {
            openExternal(it);
        }
    }

    private void showItemActions(final MediaItem it) {
        String[] opts = new String[]{"Play / Open", "Open External App", "Share", "Rename", "Move to Private Locker", "Move to Recycle Bin", "Permanent Delete"};
        String[] tags = new String[]{"\u25B6", "\u2197", "\u21E8", "\u270E", "LK", "BN", "\u2715"};
        int[] cols = new int[]{0xFF2563EB, 0xFF0EA5E9, 0xFF10B981, 0xFFF59E0B, 0xFF7C3AED, 0xFF78716C, 0xFFDC2626};
        ActionBottomSheet.show(this, it.name, it.folderTag + " \u2022 " + formatSize(it.size), opts, tags, cols, which -> {
            if (which == 0) openItem(it);
            else if (which == 1) openExternal(it);
            else if (which == 2) shareItem(it);
            else if (which == 3) renameItem(it);
            else if (which == 4) {
                PrivateLockerActivity.verifyPinAndRun(this, "Locker Mein Move Karne Ke Liye PIN Dalein", () -> {
                    if (PrivateLockerActivity.moveFileToLocker(this, it.file, it.name, it.origPath, it.type, it.mime)) {
                        Toast.makeText(this, "Private Locker mein lock ho gaya!", Toast.LENGTH_SHORT).show();
                        scanAndRender();
                    } else {
                        Toast.makeText(this, "Locker mein move nahi ho paya", Toast.LENGTH_SHORT).show();
                    }
                });
            }
            else if (which == 5) confirmDelete(it);
            else if (which == 6) confirmPermanentDeleteItemV91(it);
        });
    }

    private void showBinItemActions(final MediaItem it) {
        String[] opts = new String[]{"Restore (Wapis Lao)", "Preview / Play", "Permanent Delete"};
        String[] tags = new String[]{"\u21BA", "\u25B6", "\u2715"};
        int[] cols = new int[]{0xFF10B981, 0xFF2563EB, 0xFFDC2626};
        ActionBottomSheet.show(this, it.name, "Recycle Bin \u2022 " + formatSize(it.size), opts, tags, cols, which -> {
            if (which == 0) restoreFromBin(it);
            else if (which == 1) openItem(it);
            else if (which == 2) confirmPermanentDeleteBinItem(it);
        });
    }

    private boolean moveFileSafe(File src, File dst) {
        if (src.renameTo(dst)) return true;
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Throwable t) {
            try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
            return false;
        }
        if (!src.delete()) {
            Uri u = queryMediaStoreUri(src);
            if (u != null) {
                try { getContentResolver().delete(u, null, null); } catch (Throwable ignored) {}
            }
        }
        return true;
    }

    private void moveToRecycleBin(final MediaItem it) {
        File bin = getBinDir();
        String binName = System.currentTimeMillis() + "__" + it.name;
        File dst = new File(bin, binName);
        if (moveFileSafe(it.file, dst)) {
            try {
                JSONObject meta = new JSONObject();
                meta.put("origName", it.name);
                meta.put("origPath", it.origPath);
                meta.put("origFolder", it.folderTag);
                meta.put("type", it.type);
                meta.put("mime", it.mime);
                meta.put("deletedAt", System.currentTimeMillis());
                getSharedPreferences(PREF_BIN, MODE_PRIVATE).edit().putString(binName, meta.toString()).apply();
            } catch (Throwable ignored) {}
            MediaDeleteHelper.cleanStaleMediaStoreEntry(this, it.file);
            Toast.makeText(this, "Recycle Bin mein move ho gaya!", Toast.LENGTH_SHORT).show();
            scanAndRender();
        } else {
            Toast.makeText(this, "Recycle Bin mein move nahi ho paya", Toast.LENGTH_SHORT).show();
        }
    }

    private void restoreFromBin(final MediaItem it) {
        File target = new File(it.origPath);
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        if (target.exists()) {
            String nm = target.getName();
            int dot = nm.lastIndexOf('.');
            String stem = dot > 0 ? nm.substring(0, dot) : nm;
            String ext = dot > 0 ? nm.substring(dot) : "";
            int n = 1;
            while (target.exists()) {
                target = new File(parent, stem + "_restored" + n + ext);
                n++;
            }
        }
        if (moveFileSafe(it.file, target)) {
            getSharedPreferences(PREF_BIN, MODE_PRIVATE).edit().remove(it.file.getName()).apply();
            MediaScannerConnection.scanFile(this, new String[]{target.getAbsolutePath()}, null, null);
            Toast.makeText(this, "Restored: " + target.getName(), Toast.LENGTH_SHORT).show();
            scanAndRender();
        } else {
            Toast.makeText(this, "Restore nahi ho paya", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmPermanentDeleteBinItem(final MediaItem it) {
        ModernDialogSheet.showConfirm(
            this,
            "Permanent Delete?",
            it.name + "\n\nYeh file hamesha ke liye delete ho jayegi.",
            "Delete Forever",
            true,
            () -> {
                if (it.file.delete()) {
                    getSharedPreferences(PREF_BIN, MODE_PRIVATE).edit().remove(it.file.getName()).apply();
                    Toast.makeText(this, "Permanently deleted!", Toast.LENGTH_SHORT).show();
                    scanAndRender();
                } else {
                    Toast.makeText(this, "Delete nahi ho paya", Toast.LENGTH_SHORT).show();
                }
            }
        );
    }

    private void confirmEmptyBin() {
        if (binItems.isEmpty()) {
            Toast.makeText(this, "Recycle Bin pehle se khali hai", Toast.LENGTH_SHORT).show();
            return;
        }
        ModernDialogSheet.showConfirm(
            this,
            "Empty Recycle Bin?",
            "Sabhi " + binItems.size() + " files hamesha ke liye delete ho jayengi.",
            "Empty All",
            true,
            () -> {
                File bin = getBinDir();
                File[] list = bin.listFiles();
                if (list != null) {
                    for (File f : list) {
                        if (f != null && f.isFile() && !f.getName().startsWith(".")) {
                            try { f.delete(); } catch (Throwable ignored) {}
                        }
                    }
                }
                getSharedPreferences(PREF_BIN, MODE_PRIVATE).edit().clear().apply();
                Toast.makeText(this, "Recycle Bin khali ho gaya!", Toast.LENGTH_SHORT).show();
                scanAndRender();
            }
        );
    }

    private void showVideoPlayer(final MediaItem it) {
        ProVideoPlayer.show(this, it.file, it.name, () -> shareItem(it));
    }

    private void showAudioPlayer(final MediaItem it) {
        ProAudioPlayer.show(this, it.file, it.name, () -> shareItem(it));
    }

    private void showPhotoViewer(final MediaItem it) {
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(dp(10), dp(16), dp(10), dp(12));

        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(iv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        thumbPool.execute(() -> {
            Bitmap b = decodeThumb(it, 1080);
            if (b != null && !isFinishing()) {
                mainHandler.post(() -> { if (!isFinishing()) iv.setImageBitmap(b); });
            }
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, dp(8), 0, 0);

        Button shareBtn = makeBtn("Share", "#2E7D32");
        shareBtn.setOnClickListener(v -> shareItem(it));
        bar.addView(shareBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        clp.setMargins(dp(8), 0, 0, 0);
        bar.addView(closeBtn, clp);
        root.addView(bar);

        dlg.setContentView(root);
        dlg.show();
    }

    private Uri queryMediaStoreUri(File file) {
        if (file == null) return null;
        String abs = file.getAbsolutePath();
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
                if (c != null && c.moveToFirst()) {
                    return ContentUris.withAppendedId(base, c.getLong(0));
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private void resolveContentUri(final File file, final String mime, final UriCallback cb) {
        MediaScannerConnection.scanFile(
            this,
            new String[]{file.getAbsolutePath()},
            mime != null ? new String[]{mime} : null,
            (path, uri) -> mainHandler.post(() -> {
                Uri finalUri = uri != null ? uri : queryMediaStoreUri(file);
                cb.onUri(finalUri);
            })
        );
    }

    private void openExternal(final MediaItem it) {
        resolveContentUri(it.file, it.mime, uri -> {
            if (uri == null) {
                Toast.makeText(this, "File open nahi ho payi: " + it.name, Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(uri, it.mime);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(Intent.createChooser(i, "Open with"));
            } catch (Throwable t) {
                Toast.makeText(this, "Koi compatible app nahi mila", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void shareItem(final MediaItem it) {
        resolveContentUri(it.file, it.mime, uri -> {
            if (uri == null) {
                Toast.makeText(this, "Share URI nahi mil paya", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType(it.mime);
                i.putExtra(Intent.EXTRA_STREAM, uri);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "Share " + it.name));
            } catch (Throwable t) {
                Toast.makeText(this, "Share nahi ho paya", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void renameItem(final MediaItem it) {
        final String oldName = it.name;
        int dot = oldName.lastIndexOf('.');
        final String base = dot > 0 ? oldName.substring(0, dot) : oldName;
        final String ext = dot > 0 ? oldName.substring(dot) : "";
        ModernDialogSheet.showInput(
            this,
            "Rename File",
            (ext.isEmpty() ? "" : ("Extension " + ext + " safe rahega")),
            base,
            "Naya file naam likhein",
            "Save",
            rawText -> {
                String clean = rawText.trim().replaceAll("[^a-zA-Z0-9_\\- .]", "");
                if (clean.isEmpty()) return;
                File target = new File(it.file.getParentFile(), clean + ext);
                if (target.exists()) {
                    Toast.makeText(this, "Is naam ki file pehle se hai", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (it.file.renameTo(target)) {
                    MediaScannerConnection.scanFile(this, new String[]{it.file.getAbsolutePath(), target.getAbsolutePath()}, null, null);
                    Toast.makeText(this, "Renamed!", Toast.LENGTH_SHORT).show();
                    scanAndRender();
                } else {
                    Toast.makeText(this, "Rename nahi ho paya", Toast.LENGTH_SHORT).show();
                }
            }
        );
    }

    private void confirmDelete(final MediaItem it) {
        ModernDialogSheet.showConfirm3(
            this,
            "Recycle Bin mein bhejein?",
            it.name + "\n\nRecycle Bin se aap ise kabhi bhi wapis Restore kar sakte hain.",
            "Move to Recycle Bin",
            false,
            () -> moveToRecycleBin(it),
            "Permanent Delete",
            true,
            () -> {
                MediaDeleteHelper.Result r = MediaDeleteHelper.deleteFilesPermanently(
                    this, Collections.singletonList(it.file), REQ_DL_MULTI_DEL
                );
                if (r.awaitingSystemConfirm) return;
                if (r.deletedCount > 0) {
                    Toast.makeText(this, "Permanently deleted!", Toast.LENGTH_SHORT).show();
                    scanAndRender();
                } else {
                    Toast.makeText(this, "Delete nahi ho paya", Toast.LENGTH_SHORT).show();
                }
            }
        );
    }

    private void confirmPermanentDeleteItemV91(final MediaItem it) {
        if (it == null || it.file == null) return;
        ModernDialogSheet.showConfirm(
            this,
            "Permanent Delete?",
            "Kya aap \"" + it.name + "\" ko hamesha ke liye delete karna chahte hain?\n\nYeh Gallery, VLC aur My Downloads sab jagah se delete ho jayega.",
            "Confirm Delete",
            true,
            () -> {
                MediaDeleteHelper.Result r = MediaDeleteHelper.deleteFilesPermanently(
                    this, Collections.singletonList(it.file), REQ_DL_MULTI_DEL
                );
                if (r.awaitingSystemConfirm) return;
                if (r.deletedCount > 0) {
                    android.widget.Toast.makeText(this, "File sab jagah se permanent delete ho gayi!", android.widget.Toast.LENGTH_SHORT).show();
                    scanAndRender();
                } else {
                    android.widget.Toast.makeText(this, "File delete nahi ho payi", android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        );
    }


    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOpenTabIntent(intent);
        handleDirectAudioIntentV96(intent, false);
    }

    private void handleDirectAudioIntentV96(final android.content.Intent it, final boolean launchedFresh) {
        if (it != null && it.getBooleanExtra("open_audio_player", false)) {
            it.removeExtra("open_audio_player");
            if (ProAudioPlayer.hasActiveMedia()) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                    ProAudioPlayer.showCurrent(DownloadsLibraryActivity.this, launchedFresh ? DownloadsLibraryActivity.this::finish : null)
                );
            }
        }
    }


    private void applyCurrentSort() {
        if (sortMode == 1) {
            Collections.sort(allItems, (a, b) -> Long.compare(b.size, a.size));
        } else if (sortMode == 2) {
            Collections.sort(allItems, (a, b) -> {
                String na = a.name != null ? a.name : "";
                String nb = b.name != null ? b.name : "";
                return na.compareToIgnoreCase(nb);
            });
        } else {
            Collections.sort(allItems, (a, b) -> Long.compare(b.modified, a.modified));
        }
    }

    private String fmtBytesShort(long b) {
        if (b >= 1073741824L) return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
        if (b >= 1048576L) return String.format(Locale.US, "%.1f MB", b / 1048576.0);
        if (b >= 1024L) return String.format(Locale.US, "%.0f KB", b / 1024.0);
        return b + " B";
    }

    private void collectSafeJunkFiles(File dir, long cutoffMs, List<File> out, int depth) {
        if (dir == null || !dir.exists() || depth > 4) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            String n = f.getName();
            if (".locker".equalsIgnoreCase(n) || ".RecycleBin".equalsIgnoreCase(n)) continue;
            if (f.isDirectory()) {
                if (n.startsWith("ymdl_") || n.startsWith("ytdl_") || n.startsWith("mytube_tmp")) {
                    if (f.lastModified() < cutoffMs) {
                        collectAllInTempDir(f, out);
                        out.add(f);
                    }
                } else {
                    collectSafeJunkFiles(f, cutoffMs, out, depth + 1);
                }
            } else if (f.lastModified() < cutoffMs) {
                String nl = n.toLowerCase(Locale.US);
                if (nl.endsWith(".mytube_part") || nl.endsWith(".part") || nl.endsWith(".ytdl")
                    || nl.endsWith(".tmp") || nl.endsWith(".log") || f.length() == 0L) {
                    out.add(f);
                }
            }
        }
    }

    private void collectAllInTempDir(File dir, List<File> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) collectAllInTempDir(f, out);
            out.add(f);
        }
    }

    private long estimateSafeJunkBytes() {
        long cutoff = System.currentTimeMillis() - (5L * 60L * 1000L);
        List<File> junk = new ArrayList<>();
        try { collectSafeJunkFiles(getCacheDir(), cutoff, junk, 0); } catch (Throwable ignored) {}
        try { collectSafeJunkFiles(getBaseDir(), cutoff, junk, 0); } catch (Throwable ignored) {}
        long tot = 0L;
        for (File f : junk) {
            if (f.isFile()) tot += Math.max(0L, f.length());
        }
        return tot;
    }

    private void updateStorageMeterUi() {
        if (storageTitleTv == null) return;
        long vidB = 0L, audB = 0L, othB = 0L;
        for (MediaItem it : allItems) {
            if ("video".equals(it.type)) vidB += it.size;
            else if ("audio".equals(it.type)) audB += it.size;
            else othB += it.size;
        }
        long totB = vidB + audB + othB;
        long freeB = 0L;
        try {
            File base = getBaseDir();
            if (!base.exists()) base = Environment.getExternalStorageDirectory();
            freeB = base.getUsableSpace();
        } catch (Throwable ignored) {}

        storageTitleTv.setText("MyTube Storage: " + fmtBytesShort(totB) + "  (" + fmtBytesShort(freeB) + " free)");
        storageFreeTv.setText("Video " + fmtBytesShort(vidB) + "  •  Audio " + fmtBytesShort(audB) + "  •  Other " + fmtBytesShort(othB));

        float denom = (float) Math.max(1L, totB);
        float wV = Math.max(totB > 0 && vidB > 0 ? 0.04f : 0f, vidB / denom);
        float wA = Math.max(totB > 0 && audB > 0 ? 0.04f : 0f, audB / denom);
        float wO = Math.max(totB > 0 && othB > 0 ? 0.04f : 0f, othB / denom);
        if (totB == 0L) { wV = 0f; wA = 0f; wO = 0f; }
        try {
            ((LinearLayout.LayoutParams) segVidView.getLayoutParams()).weight = wV;
            ((LinearLayout.LayoutParams) segAudView.getLayoutParams()).weight = wA;
            ((LinearLayout.LayoutParams) segOthView.getLayoutParams()).weight = wO;
            segVidView.requestLayout();
        } catch (Throwable ignored) {}

        if (cleanJunkBtn != null) {
            long junkB = estimateSafeJunkBytes();
            cleanJunkBtn.setText(junkB >= 102400L ? ("Clean " + fmtBytesShort(junkB)) : "Clean Junk");
        }
    }

    private void runSafeJunkCleaner() {
        long cutoff = System.currentTimeMillis() - (5L * 60L * 1000L);
        List<File> junk = new ArrayList<>();
        try { collectSafeJunkFiles(getCacheDir(), cutoff, junk, 0); } catch (Throwable ignored) {}
        try { collectSafeJunkFiles(getBaseDir(), cutoff, junk, 0); } catch (Throwable ignored) {}
        long freed = 0L;
        int removed = 0;
        for (File f : junk) {
            if (f.isFile()) {
                long sz = Math.max(0L, f.length());
                if (f.delete()) {
                    freed += sz;
                    removed++;
                }
            }
        }
        for (int i = junk.size() - 1; i >= 0; i--) {
            File f = junk.get(i);
            if (f.isDirectory()) {
                try { f.delete(); } catch (Throwable ignored) {}
            }
        }
        try { DL_THUMB_CACHE.evictAll(); } catch (Throwable ignored) {}
        if (removed > 0) {
            Toast.makeText(this, "Junk saaf: " + removed + " temp files (" + fmtBytesShort(freed) + " free!)", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Cache & temp pehle se bilkul clean hai!", Toast.LENGTH_SHORT).show();
        }
        scanAndRender();
    }
}
