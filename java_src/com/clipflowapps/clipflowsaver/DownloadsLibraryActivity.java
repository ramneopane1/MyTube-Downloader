package com.clipflowapps.clipflowsaver;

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
    private boolean inBinMode = false;
    private TextView titleTv;
    private TextView infoTxt;
    private LinearLayout tabsRow;
    private LinearLayout binBar;
    private LinearLayout listLayout;
    private Button binToggleBtn;
    private Button btnAll, btnVid, btnAud, btnPho, btnPdf;
    private final List<MediaItem> allItems = new ArrayList<>();
    private final List<MediaItem> binItems = new ArrayList<>();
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
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(dp(12), dp(16), dp(12), dp(12));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        titleTv = new TextView(this);
        titleTv.setText("My Downloads");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(19);
        head.addView(titleTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        binToggleBtn = makeBtn("Bin (0)", "#4E342E");
        binToggleBtn.setTextSize(12);
        binToggleBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        binToggleBtn.setOnClickListener(v -> {
            inBinMode = !inBinMode;
            updateModeUi();
            scanAndRender();
        });
        head.addView(binToggleBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));

        Button refreshBtn = makeBtn("Refresh", "#263238");
        refreshBtn.setTextSize(12);
        refreshBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        refreshBtn.setOnClickListener(v -> scanAndRender());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        rlp.setMargins(dp(6), 0, 0, 0);
        head.addView(refreshBtn, rlp);
        root.addView(head);

        infoTxt = new TextView(this);
        infoTxt.setTextColor(Color.parseColor("#9FB0C3"));
        infoTxt.setTextSize(12);
        infoTxt.setPadding(0, dp(4), 0, dp(8));
        root.addView(infoTxt);

        tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);

        btnAll = makeTabBtn("All", TAB_ALL);
        btnVid = makeTabBtn("Video", TAB_VIDEO);
        btnAud = makeTabBtn("MP3", TAB_AUDIO);
        btnPho = makeTabBtn("Photo", TAB_PHOTO);
        btnPdf = makeTabBtn("PDF", TAB_PDF);

        addTab(tabsRow, btnAll, false);
        addTab(tabsRow, btnVid, true);
        addTab(tabsRow, btnAud, true);
        addTab(tabsRow, btnPho, true);
        addTab(tabsRow, btnPdf, true);
        root.addView(tabsRow);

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

        ScrollView sv = new ScrollView(this);
        listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(0, dp(10), 0, dp(10));
        sv.addView(listLayout);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> finish());
        root.addView(closeBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        setContentView(root);
        updateTabColors();
        updateModeUi();
        scanAndRender();
    }

    @Override
    protected void onDestroy() {
        try { thumbPool.shutdownNow(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private void updateModeUi() {
        titleTv.setText(inBinMode ? "Recycle Bin" : "My Downloads");
        tabsRow.setVisibility(inBinMode ? View.GONE : View.VISIBLE);
        binBar.setVisibility(inBinMode ? View.VISIBLE : View.GONE);
    }

    private void addTab(LinearLayout row, Button b, boolean leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        if (leftMargin) lp.setMargins(dp(5), 0, 0, 0);
        row.addView(b, lp);
    }

    private Button makeTabBtn(String label, final String tabKey) {
        Button b = makeBtn(label, "#1C2331");
        b.setTextSize(12);
        b.setPadding(dp(2), dp(2), dp(2), dp(2));
        b.setOnClickListener(v -> {
            currentTab = tabKey;
            updateTabColors();
            renderList();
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
        setBtnColor(btnAll, TAB_ALL.equals(currentTab) ? "#1976D2" : "#1C2331");
        setBtnColor(btnVid, TAB_VIDEO.equals(currentTab) ? "#1976D2" : "#1C2331");
        setBtnColor(btnAud, TAB_AUDIO.equals(currentTab) ? "#2E7D32" : "#1C2331");
        setBtnColor(btnPho, TAB_PHOTO.equals(currentTab) ? "#7B1FA2" : "#1C2331");
        setBtnColor(btnPdf, TAB_PDF.equals(currentTab) ? "#C62828" : "#1C2331");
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
        File base = getBaseDir();
        if (base.exists() && base.isDirectory()) {
            collectFiles(base);
        }
        scanBinFiles();
        Collections.sort(allItems, (a, b) -> Long.compare(b.modified, a.modified));
        Collections.sort(binItems, (a, b) -> Long.compare(b.modified, a.modified));

        binToggleBtn.setText(inBinMode ? "Downloads" : ("Bin (" + binItems.size() + ")"));
        setBtnColor(binToggleBtn, inBinMode ? "#1976D2" : (binItems.isEmpty() ? "#37474F" : "#8D2B24"));
        renderList();
    }

    private void collectFiles(File dir) {
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f == null || f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                String dn = f.getName();
                if (".RecycleBin".equalsIgnoreCase(dn) || ".locker".equalsIgnoreCase(dn)) continue;
                collectFiles(f);
            } else if (f.isFile() && f.length() > 0) {
                String low = f.getName().toLowerCase(Locale.US);
                if (low.endsWith(".part") || low.endsWith(".tmp") || low.endsWith(".ytdl")) continue;
                String[] cls = classifyName(f.getName());
                if (cls != null) {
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
        SharedPreferences sp = getSharedPreferences(PREF_BIN, MODE_PRIVATE);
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
            binItems.add(new MediaItem(f, type, mime, dispName, origPath, "From " + fTag, delTs));
        }
    }

    private void renderList() {
        listLayout.removeAllViews();
        if (inBinMode) {
            if (binItems.isEmpty()) {
                infoTxt.setText("Recycle Bin khali hai.");
                TextView empty = new TextView(this);
                empty.setText("Delete ki gayi files yahan safe rehti hain — jab chahein Restore kar sakte hain.");
                empty.setTextColor(Color.parseColor("#78909C"));
                empty.setTextSize(13);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(16), dp(48), dp(16), dp(16));
                listLayout.addView(empty);
                return;
            }
            infoTxt.setText("Recycle Bin mein " + binItems.size() + " files hain — tap karke Restore ya Delete karein");
            for (final MediaItem it : binItems) {
                listLayout.addView(buildItemRow(it, true));
            }
            return;
        }

        List<MediaItem> filtered = new ArrayList<>();
        for (MediaItem it : allItems) {
            if (TAB_ALL.equals(currentTab) || currentTab.equals(it.type)) {
                filtered.add(it);
            }
        }

        if (filtered.isEmpty()) {
            infoTxt.setText("Is category mein abhi koi downloaded file nahi hai.");
            TextView empty = new TextView(this);
            empty.setText("Download/MyTube mein files aate hi yahan dikhengi.");
            empty.setTextColor(Color.parseColor("#78909C"));
            empty.setTextSize(13);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(48), dp(16), dp(16));
            listLayout.addView(empty);
            return;
        }

        infoTxt.setText("Total " + filtered.size() + " files mili — play/view karne ke liye tap karein");
        for (final MediaItem it : filtered) {
            listLayout.addView(buildItemRow(it, false));
        }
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
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(isBinItem ? "#261B1D" : "#1C2331"));
        bg.setCornerRadius(dp(10));
        card.setBackground(bg);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cp.setMargins(0, 0, 0, dp(8));
        card.setLayoutParams(cp);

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
            thumbPool.execute(() -> {
                Bitmap bmp = decodeThumb(it, 180);
                if (bmp != null && !isFinishing()) {
                    mainHandler.post(() -> {
                        if (!isFinishing()) iv.setImageBitmap(bmp);
                    });
                }
            });
        }

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setPadding(dp(10), 0, dp(6), 0);

        TextView nameTv = new TextView(this);
        nameTv.setText(it.name);
        nameTv.setTextColor(Color.WHITE);
        nameTv.setTextSize(13);
        nameTv.setMaxLines(2);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(nameTv);

        String dt = new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date(it.modified));
        TextView metaTv = new TextView(this);
        metaTv.setText(it.folderTag + " • " + formatSize(it.size) + " • " + dt);
        metaTv.setTextColor(Color.parseColor("#90A4AE"));
        metaTv.setTextSize(11);
        metaTv.setPadding(0, dp(3), 0, 0);
        infoCol.addView(metaTv);

        card.addView(infoCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (isBinItem) {
            Button restoreBtn = makeBtn("Restore", "#2E7D32");
            restoreBtn.setTextSize(11);
            restoreBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
            restoreBtn.setOnClickListener(v -> restoreFromBin(it));
            card.addView(restoreBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
            card.setOnClickListener(v -> showBinItemActions(it));
        } else {
            Button moreBtn = makeBtn("⋮", "#263238");
            moreBtn.setTextSize(16);
            moreBtn.setOnClickListener(v -> showItemActions(it));
            card.addView(moreBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
            card.setOnClickListener(v -> openItem(it));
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
        String[] opts = new String[]{"Play / Open", "Open External App", "Share", "Rename", "Move to Private Locker", "Move to Recycle Bin"};
        new AlertDialog.Builder(this)
            .setTitle(it.name)
            .setItems(opts, (d, which) -> {
                if (which == 0) openItem(it);
                else if (which == 1) openExternal(it);
                else if (which == 2) shareItem(it);
                else if (which == 3) renameItem(it);
                else if (which == 4) {
                    if (PrivateLockerActivity.moveFileToLocker(this, it.file, it.name, it.origPath, it.type, it.mime)) {
                        Toast.makeText(this, "Private Locker mein lock ho gaya!", Toast.LENGTH_SHORT).show();
                        scanAndRender();
                    } else {
                        Toast.makeText(this, "Locker mein move nahi ho paya", Toast.LENGTH_SHORT).show();
                    }
                }
                else if (which == 5) confirmDelete(it);
            })
            .show();
    }

    private void showBinItemActions(final MediaItem it) {
        String[] opts = new String[]{"Restore (Wapis Lao)", "Preview / Play", "Permanent Delete"};
        new AlertDialog.Builder(this)
            .setTitle(it.name)
            .setItems(opts, (d, which) -> {
                if (which == 0) restoreFromBin(it);
                else if (which == 1) openItem(it);
                else if (which == 2) confirmPermanentDeleteBinItem(it);
            })
            .show();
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
            Uri oldUri = queryMediaStoreUri(it.file);
            if (oldUri != null) {
                try { getContentResolver().delete(oldUri, null, null); } catch (Throwable ignored) {}
            }
            MediaScannerConnection.scanFile(this, new String[]{it.file.getAbsolutePath()}, null, null);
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
        new AlertDialog.Builder(this)
            .setTitle("Permanent Delete?")
            .setMessage(it.name + "\n\nYeh file hamesha ke liye delete ho jayegi.")
            .setPositiveButton("Delete Forever", (d, w) -> {
                if (it.file.delete()) {
                    getSharedPreferences(PREF_BIN, MODE_PRIVATE).edit().remove(it.file.getName()).apply();
                    Toast.makeText(this, "Permanently deleted!", Toast.LENGTH_SHORT).show();
                    scanAndRender();
                } else {
                    Toast.makeText(this, "Delete nahi ho paya", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void confirmEmptyBin() {
        if (binItems.isEmpty()) {
            Toast.makeText(this, "Recycle Bin pehle se khali hai", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle("Empty Recycle Bin?")
            .setMessage("Sabhi " + binItems.size() + " files hamesha ke liye delete ho jayengi.")
            .setPositiveButton("Empty All", (d, w) -> {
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
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showVideoPlayer(final MediaItem it) {
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(dp(10), dp(16), dp(10), dp(12));

        TextView title = new TextView(this);
        title.setText(it.name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(4), 0, dp(4), dp(8));
        root.addView(title);

        FrameLayout stage = new FrameLayout(this);
        final VideoView vv = new VideoView(this);
        FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        vlp.gravity = Gravity.CENTER;
        stage.addView(vv, vlp);
        root.addView(stage, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        final SeekBar seek = new SeekBar(this);
        root.addView(seek, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView timeTv = new TextView(this);
        timeTv.setText("00:00 / 00:00");
        timeTv.setTextColor(Color.parseColor("#B0BEC5"));
        timeTv.setTextSize(11);
        timeTv.setGravity(Gravity.CENTER);
        root.addView(timeTv);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, dp(8), 0, 0);

        final Button playPause = makeBtn("Pause", "#1976D2");
        playPause.setOnClickListener(v -> {
            if (vv.isPlaying()) { vv.pause(); playPause.setText("Play"); }
            else { vv.start(); playPause.setText("Pause"); }
        });
        bar.addView(playPause, new LinearLayout.LayoutParams(0, dp(42), 1f));

        Button shareBtn = makeBtn("Share", "#2E7D32");
        shareBtn.setOnClickListener(v -> shareItem(it));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        slp.setMargins(dp(8), 0, 0, 0);
        bar.addView(shareBtn, slp);

        Button closeBtn = makeBtn("Band", "#37474F");
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        clp.setMargins(dp(8), 0, 0, 0);
        bar.addView(closeBtn, clp);
        root.addView(bar);

        final boolean[] alive = new boolean[]{true};
        final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!alive[0]) return;
                try {
                    int dur = vv.getDuration();
                    int pos = vv.getCurrentPosition();
                    if (dur > 0) {
                        seek.setMax(dur);
                        seek.setProgress(pos);
                        timeTv.setText(formatTime(pos) + " / " + formatTime(dur));
                    }
                } catch (Throwable ignored) {}
                mainHandler.postDelayed(this, 500L);
            }
        };

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) { try { vv.seekTo(progress); } catch (Throwable ignored) {} }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        vv.setVideoPath(it.file.getAbsolutePath());
        vv.setOnPreparedListener(mp -> {
            mp.setLooping(true);
            mp.start();
            mainHandler.post(tick);
        });
        vv.setOnErrorListener((mp, what, extra) -> {
            Toast.makeText(this, "External player mein khol rahe hain...", Toast.LENGTH_SHORT).show();
            dlg.dismiss();
            openExternal(it);
            return true;
        });

        dlg.setOnDismissListener(d -> {
            alive[0] = false;
            mainHandler.removeCallbacks(tick);
            try { vv.stopPlayback(); } catch (Throwable ignored) {}
        });
        dlg.setContentView(root);
        dlg.show();
    }

    private void showAudioPlayer(final MediaItem it) {
        final Dialog dlg = new Dialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(dp(18), dp(18), dp(18), dp(16));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        final ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackgroundColor(Color.parseColor("#1C2331"));
        root.addView(cover, new LinearLayout.LayoutParams(dp(180), dp(180)));

        thumbPool.execute(() -> {
            Bitmap art = decodeThumb(it, 512);
            if (art != null && !isFinishing()) {
                mainHandler.post(() -> {
                    if (!isFinishing()) cover.setImageBitmap(art);
                });
            }
        });

        TextView title = new TextView(this);
        title.setText(it.name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setPadding(0, dp(12), 0, dp(8));
        root.addView(title);

        final SeekBar seek = new SeekBar(this);
        root.addView(seek, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView timeTv = new TextView(this);
        timeTv.setText("00:00 / 00:00");
        timeTv.setTextColor(Color.parseColor("#B0BEC5"));
        timeTv.setTextSize(12);
        timeTv.setPadding(0, dp(4), 0, dp(12));
        root.addView(timeTv);

        final MediaPlayer[] mpHolder = new MediaPlayer[1];
        final boolean[] alive = new boolean[]{true};

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);

        final Button playPause = makeBtn("Pause", "#2E7D32");
        playPause.setOnClickListener(v -> {
            MediaPlayer mp = mpHolder[0];
            if (mp == null) return;
            try {
                if (mp.isPlaying()) { mp.pause(); playPause.setText("Play"); }
                else { mp.start(); playPause.setText("Pause"); }
            } catch (Throwable ignored) {}
        });
        bar.addView(playPause, new LinearLayout.LayoutParams(0, dp(42), 1f));

        Button shareBtn = makeBtn("Share", "#1976D2");
        shareBtn.setOnClickListener(v -> shareItem(it));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        slp.setMargins(dp(8), 0, 0, 0);
        bar.addView(shareBtn, slp);

        Button closeBtn = makeBtn("Band", "#37474F");
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        clp.setMargins(dp(8), 0, 0, 0);
        bar.addView(closeBtn, clp);
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!alive[0]) return;
                MediaPlayer mp = mpHolder[0];
                if (mp != null) {
                    try {
                        int dur = mp.getDuration();
                        int pos = mp.getCurrentPosition();
                        if (dur > 0) {
                            seek.setMax(dur);
                            seek.setProgress(pos);
                            timeTv.setText(formatTime(pos) + " / " + formatTime(dur));
                        }
                    } catch (Throwable ignored) {}
                }
                mainHandler.postDelayed(this, 400L);
            }
        };

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && mpHolder[0] != null) {
                    try { mpHolder[0].seekTo(progress); } catch (Throwable ignored) {}
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        try {
            MediaPlayer mp = new MediaPlayer();
            mpHolder[0] = mp;
            mp.setDataSource(it.file.getAbsolutePath());
            mp.setLooping(true);
            mp.prepare();
            mp.start();
            mainHandler.post(tick);
        } catch (Exception e) {
            Toast.makeText(this, "Audio play nahi ho paya, external app mein kholein.", Toast.LENGTH_SHORT).show();
            openExternal(it);
            return;
        }

        dlg.setOnDismissListener(d -> {
            alive[0] = false;
            mainHandler.removeCallbacks(tick);
            if (mpHolder[0] != null) {
                try { mpHolder[0].stop(); } catch (Throwable ignored) {}
                try { mpHolder[0].release(); } catch (Throwable ignored) {}
                mpHolder[0] = null;
            }
        });
        dlg.setContentView(root);
        dlg.show();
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
        try {
            Uri base = MediaStore.Files.getContentUri("external");
            String[] proj = new String[]{MediaStore.Files.FileColumns._ID};
            String sel = MediaStore.MediaColumns.DATA + "=?";
            try (Cursor c = getContentResolver().query(base, proj, sel, new String[]{file.getAbsolutePath()}, null)) {
                if (c != null && c.moveToFirst()) {
                    long id = c.getLong(0);
                    return ContentUris.withAppendedId(base, id);
                }
            }
        } catch (Throwable ignored) {}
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

        final EditText et = new EditText(this);
        et.setText(base);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setPadding(dp(16), dp(12), dp(16), dp(12));

        new AlertDialog.Builder(this)
            .setTitle("Rename File")
            .setView(et)
            .setPositiveButton("Save", (d, w) -> {
                String clean = et.getText().toString().trim().replaceAll("[^a-zA-Z0-9_\\- .]", "");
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
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void confirmDelete(final MediaItem it) {
        new AlertDialog.Builder(this)
            .setTitle("Recycle Bin mein bhejein?")
            .setMessage(it.name + "\n\nRecycle Bin se aap ise kabhi bhi wapis Restore kar sakte hain.")
            .setPositiveButton("Recycle Bin", (d, w) -> moveToRecycleBin(it))
            .setNeutralButton("Permanent Delete", (d, w) -> {
                boolean ok = it.file.delete();
                if (!ok) {
                    Uri u = queryMediaStoreUri(it.file);
                    if (u != null) {
                        try { ok = getContentResolver().delete(u, null, null) > 0; } catch (Throwable ignored) {}
                    }
                }
                if (ok) {
                    MediaScannerConnection.scanFile(this, new String[]{it.file.getAbsolutePath()}, null, null);
                    Toast.makeText(this, "Permanently deleted!", Toast.LENGTH_SHORT).show();
                    scanAndRender();
                } else {
                    Toast.makeText(this, "Delete nahi ho paya", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }
}
