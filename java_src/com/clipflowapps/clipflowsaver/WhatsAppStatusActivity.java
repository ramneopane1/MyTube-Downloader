package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.view.Gravity;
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

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WhatsAppStatusActivity extends Activity {
    private static final int REQ_WA_TREE = 4101;
    private static final int REQ_WAB_TREE = 4102;
    private static final String PREF = "mytube_wa_status_v2";
    private static final String KEY_TREE_WA = "wa_tree_uri";
    private static final String KEY_TREE_WAB = "wab_tree_uri";
    private static final String KEY_SAVED_SET = "saved_raw_names";

    private static class StatusItem {
        final String rawName;
        final String ext;
        final Uri uri;
        final boolean isVideo;
        final long lastModified;
        StatusItem(String n, String e, Uri u, boolean v, long m) {
            rawName = n; ext = e; uri = u; isVideo = v; lastModified = m;
        }
    }

    private boolean hasWA = false;
    private boolean hasWAB = false;
    private boolean currentIsBiz = false;

    private LinearLayout tabRow;
    private Button waTabBtn;
    private Button wabTabBtn;
    private Button permBtn;
    private TextView infoTxt;
    private LinearLayout gridLayout;

    private final List<StatusItem> items = new ArrayList<>();
    private final ExecutorService thumbPool = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final android.util.LruCache<String, Bitmap> thumbCache = new android.util.LruCache<>(64);
    private android.widget.ListView gridListView;
    private android.widget.BaseAdapter gridAdapter;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private boolean isPkgInstalled(String pkg, String mediaRel) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {}
        try {
            if (getPackageManager().getLaunchIntentForPackage(pkg) != null) return true;
        } catch (Throwable ignored) {}
        try {
            File f = new File(Environment.getExternalStorageDirectory(), mediaRel);
            if (f.exists() && f.isDirectory()) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    private void detectInstalledApps() {
        hasWA = isPkgInstalled("com.whatsapp", "Android/media/com.whatsapp");
        hasWAB = isPkgInstalled("com.whatsapp.w4b", "Android/media/com.whatsapp.w4b");
        if (getSavedTreeUri(false) != null) hasWA = true;
        if (getSavedTreeUri(true) != null) hasWAB = true;
        if (!hasWA && !hasWAB) {
            hasWA = true;
            hasWAB = true;
        }
        currentIsBiz = (!hasWA && hasWAB);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        detectInstalledApps();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(dp(12), dp(16), dp(12), dp(12));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(hasWA && hasWAB ? "WhatsApp Status Saver" : (hasWAB ? "WA Business Status" : "WhatsApp Status"));
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        headRow.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button refreshBtn = makeBtn("Refresh", "#263238");
        refreshBtn.setTextSize(12);
        refreshBtn.setPadding(dp(12), dp(4), dp(12), dp(4));
        refreshBtn.setOnClickListener(v -> loadCurrentTab());
        headRow.addView(refreshBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));

        root.addView(headRow);

        infoTxt = new TextView(this);
        infoTxt.setTextColor(Color.parseColor("#B0BEC5"));
        infoTxt.setTextSize(12);
        infoTxt.setPadding(0, dp(6), 0, dp(8));
        root.addView(infoTxt);

        // Separate Tabs ONLY when both WhatsApp and WA Business are installed
        tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        if (hasWA && hasWAB) {
            waTabBtn = makeBtn("WhatsApp", "#1976D2");
            waTabBtn.setOnClickListener(v -> switchTab(false));
            tabRow.addView(waTabBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));

            wabTabBtn = makeBtn("WA Business", "#1C2331");
            wabTabBtn.setOnClickListener(v -> switchTab(true));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            bp.setMargins(dp(8), 0, 0, 0);
            tabRow.addView(wabTabBtn, bp);
            root.addView(tabRow);
        }

        // One-time folder permission button (auto-hidden once granted!)
        permBtn = makeBtn("Folder Allow Karo (1 Baar)", "#1976D2");
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        plp.setMargins(0, dp(10), 0, 0);
        permBtn.setOnClickListener(v -> requestWaFolder(currentIsBiz));
        permBtn.setVisibility(View.GONE);
        root.addView(permBtn, plp);

        gridListView = new android.widget.ListView(this);
        gridListView.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        gridListView.setDividerHeight(0);
        gridListView.setPadding(0, dp(10), 0, dp(10));
        gridListView.setClipToPadding(false);
        gridAdapter = createStatusAdapter();
        gridListView.setAdapter(gridAdapter);
        root.addView(gridListView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> finish());
        root.addView(closeBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        setContentView(root);
        ThemeSyncManager.attachLiveThemeObserver(this, root);
        updateTabStyles();
        loadCurrentTab();
    }

    @Override
    protected void onDestroy() {
        try { thumbCache.evictAll(); } catch (Throwable ignored) {}
        try { thumbPool.shutdownNow(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private Button makeBtn(String txt, String hex) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTextSize(13);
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

    private void switchTab(boolean isBiz) {
        currentIsBiz = isBiz;
        updateTabStyles();
        loadCurrentTab();
    }

    private void updateTabStyles() {
        if (waTabBtn != null && wabTabBtn != null) {
            setBtnColor(waTabBtn, currentIsBiz ? "#1C2331" : "#1976D2");
            setBtnColor(wabTabBtn, currentIsBiz ? "#00796B" : "#1C2331");
        }
    }

    private Uri getSavedTreeUri(boolean isBiz) {
        SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
        String s = sp.getString(isBiz ? KEY_TREE_WAB : KEY_TREE_WA, null);
        // Migrate old single-key permission if present for WhatsApp
        if (s == null && !isBiz) {
            String old = getSharedPreferences("mytube_wa_status", MODE_PRIVATE).getString("wa_tree_uri", null);
            if (old != null && !old.toLowerCase().contains("w4b")) {
                sp.edit().putString(KEY_TREE_WA, old).apply();
                s = old;
            }
        }
        return s != null ? Uri.parse(s) : null;
    }

    private boolean hasPersistedReadAccess(Uri treeUri) {
        if (treeUri == null) return false;
        try {
            List<UriPermission> perms = getContentResolver().getPersistedUriPermissions();
            for (UriPermission p : perms) {
                if (p.isReadPermission() && treeUri.equals(p.getUri())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void requestWaFolder(boolean business) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            if (Build.VERSION.SDK_INT >= 26) {
                String rel = business
                    ? "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
                    : "Android/media/com.whatsapp/WhatsApp/Media/.Statuses";
                Uri initial = Uri.parse("content://com.android.externalstorage.documents/document/primary:" + Uri.encode(rel));
                intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial);
            }
            startActivityForResult(intent, business ? REQ_WAB_TREE : REQ_WA_TREE);
        } catch (Exception e) {
            Toast.makeText(this, "Folder picker nahi khul paya", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if ((req == REQ_WA_TREE || req == REQ_WAB_TREE) && res == RESULT_OK && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            boolean isBiz = (req == REQ_WAB_TREE);
            try {
                getContentResolver().takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            getSharedPreferences(PREF, MODE_PRIVATE)
                .edit()
                .putString(isBiz ? KEY_TREE_WAB : KEY_TREE_WA, treeUri.toString())
                .apply();
            currentIsBiz = isBiz;
            updateTabStyles();
            loadCurrentTab();
        }
    }

    private void loadCurrentTab() {
        items.clear();
        if (gridAdapter != null) gridAdapter.notifyDataSetChanged();

        String appLabel = currentIsBiz ? "WA Business" : "WhatsApp";
        Uri treeUri = getSavedTreeUri(currentIsBiz);
        if (treeUri == null || !hasPersistedReadAccess(treeUri)) {
            permBtn.setText(appLabel + " Folder Allow Karo (Sirf 1 Baar)");
            setBtnColor(permBtn, currentIsBiz ? "#00796B" : "#1976D2");
            permBtn.setVisibility(View.VISIBLE);
            infoTxt.setText(appLabel + " ke status dekhne ke liye bas 1 baar 'Use this folder' allow karein:");
            return;
        }

        // Permission already saved permanently -> hide folder button!
        permBtn.setVisibility(View.GONE);

        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId);
            String[] cols = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            };
            ContentResolver cr = getContentResolver();
            try (Cursor c = cr.query(childrenUri, cols, null, null, null)) {
                if (c != null) {
                    while (c.moveToNext()) {
                        String id = c.getString(0);
                        String name = c.getString(1);
                        long mod = 0L;
                        try { mod = c.getLong(2); } catch (Throwable ignored) {}
                        if (name == null || name.startsWith(".")) continue;
                        String low = name.toLowerCase(Locale.US);
                        String ext = null;
                        boolean isVid = false;
                        if (low.endsWith(".mp4")) { ext = "mp4"; isVid = true; }
                        else if (low.endsWith(".jpg") || low.endsWith(".jpeg")) { ext = "jpg"; }
                        else if (low.endsWith(".png")) { ext = "png"; }
                        else if (low.endsWith(".webp")) { ext = "webp"; }
                        if (ext != null) {
                            Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                            items.add(new StatusItem(name, ext, fileUri, isVid, mod));
                        }
                    }
                }
            }
        } catch (Exception e) {
            permBtn.setText(appLabel + " Folder Dubara Allow Karo");
            permBtn.setVisibility(View.VISIBLE);
            infoTxt.setText(appLabel + " folder access dubara allow karein.");
            return;
        }

        if (items.isEmpty()) {
            infoTxt.setText(appLabel + " mein abhi koi status nahi mila. Pehle " + appLabel + " mein status dekhein, phir Refresh dabayein.");
            return;
        }

        Collections.sort(items, (a, b) -> Long.compare(b.lastModified, a.lastModified));
        infoTxt.setText(appLabel + ": " + items.size() + " Status mile (dekhne ke liye tap karein, naam ke liye ✎ dabayein)");

        if (gridAdapter != null) gridAdapter.notifyDataSetChanged();
    }

    private String makeDefaultSaveName(StatusItem it) {
        String prefix = currentIsBiz ? "WA_Business_" : "WhatsApp_";
        long ts = it.lastModified > 0 ? it.lastModified : System.currentTimeMillis();
        String dt = new SimpleDateFormat("ddMMM_hh-mm-ssa", Locale.US).format(new Date(ts));
        return prefix + dt + "." + it.ext;
    }

    private boolean isAlreadySaved(String rawName) {
        try {
            Set<String> s = getSharedPreferences(PREF, MODE_PRIVATE).getStringSet(KEY_SAVED_SET, Collections.emptySet());
            return s != null && s.contains(rawName);
        } catch (Throwable t) { return false; }
    }

    private void markSaved(String rawName) {
        try {
            SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
            Set<String> prev = sp.getStringSet(KEY_SAVED_SET, Collections.emptySet());
            Set<String> next = new HashSet<>(prev != null ? prev : Collections.emptySet());
            next.add(rawName);
            sp.edit().putStringSet(KEY_SAVED_SET, next).apply();
        } catch (Throwable ignored) {}
    }

    private static class CardHolder {
        LinearLayout card; FrameLayout mediaBox; ImageView thumb; TextView badge; Button saveBtn, renameBtn;
    }
    private static class PairHolder { CardHolder c1, c2; View spacer; }

    private CardHolder makeCardHolder() {
        CardHolder ch = new CardHolder();
        ch.card = new LinearLayout(this); ch.card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cbg = new GradientDrawable(); cbg.setColor(Color.parseColor("#1C2331")); cbg.setCornerRadius(dp(10));
        ch.card.setBackground(cbg); ch.card.setPadding(dp(6), dp(6), dp(6), dp(6));
        ch.mediaBox = new FrameLayout(this); ch.mediaBox.setBackgroundColor(Color.parseColor("#0B0F17"));
        ch.thumb = new ImageView(this); ch.thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ch.mediaBox.addView(ch.thumb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));
        ch.badge = new TextView(this); ch.badge.setTextColor(Color.WHITE); ch.badge.setTextSize(10);
        ch.badge.setPadding(dp(7), dp(3), dp(7), dp(3));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.TOP | Gravity.START; blp.setMargins(dp(6), dp(6), 0, 0);
        ch.mediaBox.addView(ch.badge, blp);
        ch.card.addView(ch.mediaBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(170)));
        LinearLayout actRow = new LinearLayout(this); actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36));
        arp.setMargins(0, dp(6), 0, 0);
        ch.saveBtn = makeBtn("Save", "#2E7D32"); ch.saveBtn.setTextSize(12);
        actRow.addView(ch.saveBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        ch.renameBtn = makeBtn("✎", "#37474F"); ch.renameBtn.setTextSize(14);
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(dp(40), ViewGroup.LayoutParams.MATCH_PARENT);
        rbp.setMargins(dp(5), 0, 0, 0);
        actRow.addView(ch.renameBtn, rbp);
        ch.card.addView(actRow, arp);
        return ch;
    }

    private void bindCardHolder(final CardHolder ch, final StatusItem it) {
        ch.badge.setText(it.isVideo ? "▶ VIDEO" : "PHOTO");
        GradientDrawable bbg = new GradientDrawable();
        bbg.setColor(Color.parseColor(it.isVideo ? "#CC000000" : "#AA1976D2")); bbg.setCornerRadius(dp(6));
        ch.badge.setBackground(bbg);
        boolean saved = isAlreadySaved(it.rawName);
        ch.saveBtn.setText(saved ? "Saved ✓" : "Save");
        setBtnColor(ch.saveBtn, saved ? "#455A64" : "#2E7D32");
        ch.saveBtn.setOnClickListener(v -> saveStatusFile(it, makeDefaultSaveName(it), ch.saveBtn));
        ch.renameBtn.setOnClickListener(v -> showRenameSaveDialog(it, ch.saveBtn));
        ch.mediaBox.setOnClickListener(v -> showPreviewDialog(it, ch.saveBtn));
        final String key = it.uri.toString() + "|" + it.lastModified;
        ch.thumb.setTag(key);
        Bitmap cached = thumbCache.get(key);
        if (cached != null && !cached.isRecycled()) { ch.thumb.setImageBitmap(cached); }
        else {
            ch.thumb.setImageDrawable(null);
            thumbPool.execute(() -> {
                Bitmap bmp = decodeThumbnail(it.uri, it.isVideo, 360);
                if (bmp != null) {
                    thumbCache.put(key, bmp);
                    if (!isFinishing()) mainHandler.post(() -> {
                        if (!isFinishing() && key.equals(ch.thumb.getTag())) ch.thumb.setImageBitmap(bmp);
                    });
                }
            });
        }
    }

    private android.widget.BaseAdapter createStatusAdapter() {
        return new android.widget.BaseAdapter() {
            @Override public int getCount() { return (items.size() + 1) / 2; }
            @Override public Object getItem(int pos) { return pos; }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                LinearLayout row; PairHolder ph;
                if (cv instanceof LinearLayout && cv.getTag() instanceof PairHolder) {
                    row = (LinearLayout) cv; ph = (PairHolder) cv.getTag();
                } else {
                    row = new LinearLayout(WhatsAppStatusActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL); row.setPadding(0, 0, 0, dp(10));
                    ph = new PairHolder();
                    ph.c1 = makeCardHolder();
                    LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    lp1.setMargins(0, 0, dp(5), 0);
                    row.addView(ph.c1.card, lp1);
                    ph.c2 = makeCardHolder();
                    LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    lp2.setMargins(dp(5), 0, 0, 0);
                    row.addView(ph.c2.card, lp2);
                    ph.spacer = new View(WhatsAppStatusActivity.this);
                    row.addView(ph.spacer, new LinearLayout.LayoutParams(0, 1, 1f));
                    row.setTag(ph);
                }
                int idx = pos * 2;
                bindCardHolder(ph.c1, items.get(idx));
                if (idx + 1 < items.size()) {
                    ph.c2.card.setVisibility(View.VISIBLE); ph.spacer.setVisibility(View.GONE);
                    bindCardHolder(ph.c2, items.get(idx + 1));
                } else {
                    ph.c2.card.setVisibility(View.GONE); ph.spacer.setVisibility(View.VISIBLE);
                }
                return row;
            }
        };
    }

    private LinearLayout buildCard(StatusItem it) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Color.parseColor("#1C2331"));
        cbg.setCornerRadius(dp(10));
        card.setBackground(cbg);
        card.setPadding(dp(6), dp(6), dp(6), dp(6));

        FrameLayout mediaBox = new FrameLayout(this);
        mediaBox.setBackgroundColor(Color.parseColor("#0B0F17"));

        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mediaBox.addView(thumb, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));

        TextView badge = new TextView(this);
        badge.setText(it.isVideo ? "▶ VIDEO" : "PHOTO");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(10);
        GradientDrawable bbg = new GradientDrawable();
        bbg.setColor(Color.parseColor(it.isVideo ? "#CC000000" : "#AA1976D2"));
        bbg.setCornerRadius(dp(6));
        badge.setBackground(bbg);
        badge.setPadding(dp(7), dp(3), dp(7), dp(3));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.TOP | Gravity.START;
        blp.setMargins(dp(6), dp(6), 0, 0);
        mediaBox.addView(badge, blp);

        card.addView(mediaBox, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(170)));

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(36));
        arp.setMargins(0, dp(6), 0, 0);

        boolean alreadySaved = isAlreadySaved(it.rawName);
        Button saveBtn = makeBtn(alreadySaved ? "Saved ✓" : "Save", alreadySaved ? "#455A64" : "#2E7D32");
        saveBtn.setTextSize(12);
        saveBtn.setOnClickListener(v -> saveStatusFile(it, makeDefaultSaveName(it), saveBtn));
        actRow.addView(saveBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        Button renameBtn = makeBtn("✎", "#37474F");
        renameBtn.setTextSize(14);
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(dp(40), ViewGroup.LayoutParams.MATCH_PARENT);
        rbp.setMargins(dp(5), 0, 0, 0);
        renameBtn.setOnClickListener(v -> showRenameSaveDialog(it, saveBtn));
        actRow.addView(renameBtn, rbp);

        card.addView(actRow, arp);

        mediaBox.setOnClickListener(v -> showPreviewDialog(it, saveBtn));

        thumbPool.execute(() -> {
            Bitmap bmp = decodeThumbnail(it.uri, it.isVideo, 360);
            if (bmp != null && !isFinishing()) {
                mainHandler.post(() -> {
                    if (!isFinishing()) thumb.setImageBitmap(bmp);
                });
            }
        });

        return card;
    }

    private void showRenameSaveDialog(StatusItem it, Button cardSaveBtn) {
        EditText et = new EditText(this);
        et.setHint("Naam likho (jaise: Rahul)");
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        et.setPadding(dp(16), dp(12), dp(16), dp(12));

        new AlertDialog.Builder(this)
            .setTitle("Naam se Status Save Karo")
            .setView(et)
            .setPositiveButton("Save", (d, w) -> {
                String raw = et.getText().toString().trim().replaceAll("[^a-zA-Z0-9_\\- ]", "").replaceAll("\\s+", "_");
                if (raw.isEmpty()) {
                    saveStatusFile(it, makeDefaultSaveName(it), cardSaveBtn);
                } else {
                    String dt = new SimpleDateFormat("ddMMM_hh-mm", Locale.US).format(new Date(it.lastModified > 0 ? it.lastModified : System.currentTimeMillis()));
                    saveStatusFile(it, raw + "_" + dt + "." + it.ext, cardSaveBtn);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private Bitmap decodeThumbnail(Uri uri, boolean isVideo, int maxSide) {
        if (isVideo) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(this, uri);
                Bitmap frame = mmr.getFrameAtTime(1000000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame == null) frame = mmr.getFrameAtTime(-1L);
                if (frame != null && (frame.getWidth() > maxSide || frame.getHeight() > maxSide)) {
                    float sc = Math.min((float) maxSide / frame.getWidth(), (float) maxSide / frame.getHeight());
                    Bitmap scaled = Bitmap.createScaledBitmap(
                        frame,
                        Math.max(1, Math.round(frame.getWidth() * sc)),
                        Math.max(1, Math.round(frame.getHeight() * sc)),
                        true
                    );
                    if (scaled != frame) frame.recycle();
                    return scaled;
                }
                return frame;
            } catch (Throwable ignored) {
                return null;
            } finally {
                try { mmr.release(); } catch (Throwable ignored) {}
            }
        } else {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) return null;
                    BitmapFactory.decodeStream(in, null, o);
                }
                int sample = 1;
                while ((o.outWidth / sample) > maxSide * 2 || (o.outHeight / sample) > maxSide * 2) {
                    sample *= 2;
                }
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                try (InputStream in2 = getContentResolver().openInputStream(uri)) {
                    if (in2 == null) return null;
                    return BitmapFactory.decodeStream(in2, null, o2);
                }
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private void showPreviewDialog(StatusItem it, Button cardSaveBtn) {
        Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(dp(12), dp(18), dp(12), dp(14));

        FrameLayout stage = new FrameLayout(this);
        VideoView[] vvHolder = new VideoView[1];

        if (it.isVideo) {
            VideoView vv = new VideoView(this);
            vvHolder[0] = vv;
            FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            vlp.gravity = Gravity.CENTER;
            stage.addView(vv, vlp);
            vv.setVideoURI(it.uri);
            vv.setOnPreparedListener(mp -> {
                mp.setLooping(true);
                mp.start();
            });
            vv.setOnErrorListener((mp, what, extra) -> {
                Toast.makeText(this, "Video preview load nahi ho paya, direct Save kar sakte hain.", Toast.LENGTH_SHORT).show();
                return true;
            });
        } else {
            ImageView fullImg = new ImageView(this);
            fullImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
            stage.addView(fullImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            thumbPool.execute(() -> {
                Bitmap bmp = decodeThumbnail(it.uri, false, 1080);
                if (bmp != null && !isFinishing()) {
                    mainHandler.post(() -> {
                        if (!isFinishing()) fullImg.setImageBitmap(bmp);
                    });
                }
            });
        }

        root.addView(stage, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, dp(10), 0, 0);

        Button saveBtn = makeBtn(isAlreadySaved(it.rawName) ? "Saved ✓" : "Save", "#2E7D32");
        saveBtn.setOnClickListener(v -> {
            saveStatusFile(it, makeDefaultSaveName(it), saveBtn);
            if (cardSaveBtn != null) {
                cardSaveBtn.setText("Saved ✓");
                setBtnColor(cardSaveBtn, "#455A64");
            }
        });
        bar.addView(saveBtn, new LinearLayout.LayoutParams(0, dp(44), 1f));

        Button nameBtn = makeBtn("Naam se Save", "#1976D2");
        nameBtn.setOnClickListener(v -> showRenameSaveDialog(it, cardSaveBtn));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        nlp.setMargins(dp(8), 0, 0, 0);
        bar.addView(nameBtn, nlp);

        Button closeBtn = makeBtn("Band", "#37474F");
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(72), dp(44));
        clp.setMargins(dp(8), 0, 0, 0);
        bar.addView(closeBtn, clp);

        root.addView(bar);

        dlg.setOnDismissListener(d -> {
            if (vvHolder[0] != null) {
                try { vvHolder[0].stopPlayback(); } catch (Throwable ignored) {}
            }
        });
        dlg.setContentView(root);
        dlg.show();
    }

    private void saveStatusFile(StatusItem it, String outFileName, Button btn) {
        try {
            String sub = currentIsBiz ? "MyTube/WA_Business_Status" : "MyTube/WhatsAppStatus";
            String mime = it.isVideo ? "video/mp4" : ("png".equals(it.ext) ? "image/png" : ("webp".equals(it.ext) ? "image/webp" : "image/jpeg"));
            boolean saved = false;
            if (Build.VERSION.SDK_INT >= 29) {
                Uri inserted = null;
                try {
                    android.content.ContentValues cv = new android.content.ContentValues();
                    cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, outFileName);
                    cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime);
                    cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + sub);
                    cv.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
                    inserted = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (inserted != null) {
                        try (InputStream in = getContentResolver().openInputStream(it.uri);
                             java.io.OutputStream out = getContentResolver().openOutputStream(inserted)) {
                            if (in == null || out == null) throw new Exception("Stream open failed");
                            byte[] buf = new byte[16384];
                            int n;
                            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        }
                        android.content.ContentValues done = new android.content.ContentValues();
                        done.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                        getContentResolver().update(inserted, done, null, null);
                        saved = true;
                    }
                } catch (Throwable t) {
                    if (inserted != null) { try { getContentResolver().delete(inserted, null, null); } catch (Throwable ignored) {} }
                }
            }
            if (!saved) {
                File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), sub);
                if (!outDir.exists()) outDir.mkdirs();
                File outFile = new File(outDir, outFileName);
                try (InputStream in = getContentResolver().openInputStream(it.uri);
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    if (in == null) throw new Exception("Status file nahi mila");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                } catch (Exception ex) {
                    try { if (outFile.exists() && outFile.length() == 0) outFile.delete(); } catch (Throwable ignored) {}
                    throw ex;
                }
                MediaScannerConnection.scanFile(this, new String[]{outFile.getAbsolutePath()}, new String[]{mime}, null);
            }
            markSaved(it.rawName);
            if (gridAdapter != null) gridAdapter.notifyDataSetChanged();
            if (btn != null) {
                btn.setText("Saved ✓");
                setBtnColor(btn, "#455A64");
            }
            Toast.makeText(this, "Saved: " + outFileName, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Save nahi ho paya: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
