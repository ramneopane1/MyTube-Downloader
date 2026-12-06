package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Intent;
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
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WhatsAppStatusActivity extends Activity {
    private static final int REQ_WA_TREE = 4101;
    private static final String PREF = "mytube_wa_status";
    private static final String KEY_TREE = "wa_tree_uri";

    private static class StatusItem {
        final String name;
        final Uri uri;
        final boolean isVideo;
        final long lastModified;
        StatusItem(String n, Uri u, boolean v, long m) {
            name = n; uri = u; isVideo = v; lastModified = m;
        }
    }

    private LinearLayout gridLayout;
    private TextView infoTxt;
    private final List<StatusItem> items = new ArrayList<>();
    private final ExecutorService thumbPool = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(dp(12), dp(18), dp(12), dp(12));

        TextView title = new TextView(this);
        title.setText("WhatsApp Status Saver");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        infoTxt = new TextView(this);
        infoTxt.setText("Pehle WhatsApp mein status dekh lein, phir yahan preview dekh kar save karein.");
        infoTxt.setTextColor(Color.parseColor("#B0BEC5"));
        infoTxt.setTextSize(12);
        infoTxt.setPadding(0, dp(6), 0, dp(10));
        infoTxt.setGravity(Gravity.CENTER);
        root.addView(infoTxt);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        Button pickBtn = makeBtn("WhatsApp Folder", "#1976D2");
        pickBtn.setOnClickListener(v -> requestWaFolder(false));
        btnRow.addView(pickBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button bizBtn = makeBtn("WA Business", "#00796B");
        bizBtn.setOnClickListener(v -> requestWaFolder(true));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bp.setMargins(dp(8), 0, 0, 0);
        btnRow.addView(bizBtn, bp);

        root.addView(btnRow);

        ScrollView sv = new ScrollView(this);
        gridLayout = new LinearLayout(this);
        gridLayout.setOrientation(LinearLayout.VERTICAL);
        gridLayout.setPadding(0, dp(12), 0, dp(12));
        sv.addView(gridLayout);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> finish());
        root.addView(closeBtn);

        setContentView(root);
        loadSavedTree();
    }

    @Override
    protected void onDestroy() {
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
            startActivityForResult(intent, REQ_WA_TREE);
        } catch (Exception e) {
            Toast.makeText(this, "Folder picker nahi khul paya", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_WA_TREE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            getSharedPreferences(PREF, MODE_PRIVATE).edit().putString(KEY_TREE, treeUri.toString()).apply();
            loadStatusesFromTree(treeUri);
        }
    }

    private void loadSavedTree() {
        String saved = getSharedPreferences(PREF, MODE_PRIVATE).getString(KEY_TREE, null);
        if (saved != null) {
            loadStatusesFromTree(Uri.parse(saved));
        } else {
            infoTxt.setText("Upar 'WhatsApp Folder' dabakar .Statuses folder allow karein.");
        }
    }

    private void loadStatusesFromTree(Uri treeUri) {
        gridLayout.removeAllViews();
        items.clear();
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
                        String low = name.toLowerCase();
                        boolean isVid = low.endsWith(".mp4");
                        boolean isImg = low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp");
                        if (isVid || isImg) {
                            Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                            items.add(new StatusItem(name, fileUri, isVid, mod));
                        }
                    }
                }
            }
        } catch (Exception e) {
            infoTxt.setText("Folder access dubara allow karein ('WhatsApp Folder' dabayein).");
            return;
        }

        if (items.isEmpty()) {
            infoTxt.setText("Koi status nahi mila. Pehle WhatsApp mein status dekhein, phir yahan aayein.");
            return;
        }

        Collections.sort(items, (a, b) -> Long.compare(b.lastModified, a.lastModified));
        infoTxt.setText("Total " + items.size() + " Status mile — dekhne ke liye photo/video par tap karein:");

        for (int i = 0; i < items.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rp.setMargins(0, 0, 0, dp(10));

            LinearLayout c1 = buildCard(items.get(i));
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp1.setMargins(0, 0, dp(5), 0);
            row.addView(c1, lp1);

            if (i + 1 < items.size()) {
                LinearLayout c2 = buildCard(items.get(i + 1));
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                lp2.setMargins(dp(5), 0, 0, 0);
                row.addView(c2, lp2);
            } else {
                LinearLayout spacer = new LinearLayout(this);
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                lp2.setMargins(dp(5), 0, 0, 0);
                row.addView(spacer, lp2);
            }
            gridLayout.addView(row, rp);
        }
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
            ViewGroup.LayoutParams.MATCH_PARENT, dp(175)));

        TextView badge = new TextView(this);
        badge.setText(it.isVideo ? "▶ VIDEO" : "PHOTO");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(11);
        GradientDrawable bbg = new GradientDrawable();
        bbg.setColor(Color.parseColor(it.isVideo ? "#CC000000" : "#991976D2"));
        bbg.setCornerRadius(dp(6));
        badge.setBackground(bbg);
        badge.setPadding(dp(8), dp(3), dp(8), dp(3));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.TOP | Gravity.START;
        blp.setMargins(dp(6), dp(6), 0, 0);
        mediaBox.addView(badge, blp);

        card.addView(mediaBox, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(175)));

        boolean alreadySaved = isAlreadySaved(it.name);
        Button saveBtn = makeBtn(alreadySaved ? "Saved ✓" : "Save", alreadySaved ? "#455A64" : "#2E7D32");
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(38));
        sbp.setMargins(0, dp(6), 0, 0);
        saveBtn.setOnClickListener(v -> saveStatusFile(it.uri, it.name, saveBtn));
        card.addView(saveBtn, sbp);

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

    private boolean isAlreadySaved(String name) {
        try {
            File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube/WhatsAppStatus");
            return new File(outDir, name).exists();
        } catch (Throwable t) { return false; }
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

        Button saveBtn = makeBtn(isAlreadySaved(it.name) ? "Saved ✓" : "Save Status", "#2E7D32");
        saveBtn.setOnClickListener(v -> {
            saveStatusFile(it.uri, it.name, saveBtn);
            if (cardSaveBtn != null) {
                cardSaveBtn.setText("Saved ✓");
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(Color.parseColor("#455A64"));
                gd.setCornerRadius(dp(8));
                cardSaveBtn.setBackground(gd);
            }
        });
        bar.addView(saveBtn, new LinearLayout.LayoutParams(0, dp(44), 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        clp.setMargins(dp(10), 0, 0, 0);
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

    private void saveStatusFile(Uri srcUri, String name, Button btn) {
        try {
            File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube/WhatsAppStatus");
            if (!outDir.exists()) outDir.mkdirs();
            File outFile = new File(outDir, name);
            try (InputStream in = getContentResolver().openInputStream(srcUri);
                 FileOutputStream out = new FileOutputStream(outFile)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            MediaScannerConnection.scanFile(this, new String[]{outFile.getAbsolutePath()}, null, null);
            if (btn != null) {
                btn.setText("Saved ✓");
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(Color.parseColor("#455A64"));
                gd.setCornerRadius(dp(8));
                btn.setBackground(gd);
            }
            Toast.makeText(this, "Status saved! Gallery mein check karein.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Save nahi ho paya: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
