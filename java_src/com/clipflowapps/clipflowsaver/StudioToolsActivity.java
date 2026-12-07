package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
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
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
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
    private static final int REQ_PICK_MEDIA = 8851;

    private static class MediaEntry {
        final String name;
        final String folder;
        final long size;
        final long modified;
        final File file;
        final Uri uri;
        final boolean isAudio;

        MediaEntry(String nm, String fld, long sz, long mod, File f, Uri u, boolean aud) {
            name = nm;
            folder = fld;
            size = sz;
            modified = mod;
            file = f;
            uri = u;
            isAudio = aud;
        }
    }

    private String mode = MODE_STATUS;
    private String ffmpegBin = "";
    private String libDir = "";

    private Button tabStatus, tabMp3, tabTrim;
    private TextView descTv;
    private LinearLayout listLayout;
    private final List<MediaEntry> mediaList = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ffmpegBin = getIntent() != null && getIntent().getStringExtra("ffmpeg_bin") != null
            ? getIntent().getStringExtra("ffmpeg_bin") : "";
        libDir = getIntent() != null && getIntent().getStringExtra("lib_dir") != null
            ? getIntent().getStringExtra("lib_dir") : "";
        resolveFfmpegFallback();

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
        descTv.setPadding(0, dp(4), 0, dp(10));
        root.addView(descTv);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabStatus = makeBtn("30s Status", "#1976D2");
        tabMp3 = makeBtn("Vid → MP3", "#1C2331");
        tabTrim = makeBtn("Trim / Ring", "#1C2331");

        tabStatus.setOnClickListener(v -> switchMode(MODE_STATUS));
        tabMp3.setOnClickListener(v -> switchMode(MODE_MP3));
        tabTrim.setOnClickListener(v -> switchMode(MODE_TRIM));

        tabs.addView(tabStatus, new LinearLayout.LayoutParams(0, dp(38), 1f));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        lp2.setMargins(dp(6), 0, 0, 0);
        tabs.addView(tabMp3, lp2);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        lp3.setMargins(dp(6), 0, 0, 0);
        tabs.addView(tabTrim, lp3);
        root.addView(tabs);

        Button pickGalleryBtn = makeBtn("+ Gallery / File Manager Se Chuno", "#00695C");
        pickGalleryBtn.setOnClickListener(v -> showSourcePickerPopup());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        plp.setMargins(0, dp(10), 0, dp(6));
        root.addView(pickGalleryBtn, plp);

        ScrollView sv = new ScrollView(this);
        listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(0, dp(4), 0, dp(10));
        sv.addView(listLayout);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> finish());
        root.addView(closeBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        setContentView(root);
        switchMode(MODE_STATUS);
    }

    @Override
    protected void onDestroy() {
        try { worker.shutdownNow(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private void resolveFfmpegFallback() {
        if (!ffmpegBin.isEmpty() && new File(ffmpegBin).exists()) return;
        String nd = getApplicationInfo() != null ? getApplicationInfo().nativeLibraryDir : "";
        if (nd != null && !nd.isEmpty()) {
            File f1 = new File(nd, "libffmpeg.so");
            File f2 = new File(nd, "ffmpeg");
            if (f1.exists()) { ffmpegBin = f1.getAbsolutePath(); libDir = nd; return; }
            if (f2.exists()) { ffmpegBin = f2.getAbsolutePath(); libDir = nd; return; }
        }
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
        setBtnHex(tabStatus, MODE_STATUS.equals(m) ? "#1976D2" : "#1C2331");
        setBtnHex(tabMp3, MODE_MP3.equals(m) ? "#2E7D32" : "#1C2331");
        setBtnHex(tabTrim, MODE_TRIM.equals(m) ? "#7B1FA2" : "#1C2331");

        if (MODE_STATUS.equals(m)) {
            descTv.setText("Lambe video ko 1 tap mein 30-30 second ke WhatsApp Status clips mein kaatein.");
        } else if (MODE_MP3.equals(m)) {
            descTv.setText("Kisi bhi local ya downloaded video ko turant MP3 gaane mein badlein.");
        } else {
            descTv.setText("Video ya MP3 ka pasandida hissa (Start se End time) cut karke Ringtone/Clip banayein.");
        }
        scanFilesAndRender();
    }

    private void showSourcePickerPopup() {
        if (MODE_TRIM.equals(mode)) {
            String[] opts = new String[]{
                "Audio / Music Apps Se Chuno",
                "Gallery / Video Apps Se Chuno",
                "File Manager (Home Page) Se Chuno"
            };
            new AlertDialog.Builder(this)
                .setTitle("Audio ya Video Kahan Se Chunein?")
                .setItems(opts, (d, which) -> {
                    if (which == 0) openAudioAppsPicker();
                    else if (which == 1) openVideoGalleryPicker();
                    else openFileManagerHome("*/*", new String[]{"video/*", "audio/*"});
                })
                .setNegativeButton("Cancel", null)
                .show();
        } else {
            String[] opts = new String[]{
                "Gallery / Video Apps Se Chuno",
                "File Manager (Home Page) Se Chuno"
            };
            new AlertDialog.Builder(this)
                .setTitle("Video Kahan Se Chunein?")
                .setItems(opts, (d, which) -> {
                    if (which == 0) openVideoGalleryPicker();
                    else openFileManagerHome("video/*", null);
                })
                .setNegativeButton("Cancel", null)
                .show();
        }
    }

    private void openVideoGalleryPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
            i.setType("video/*");
            startActivityForResult(Intent.createChooser(i, "Gallery / Video App Chunein"), REQ_PICK_MEDIA);
        } catch (Throwable t) {
            try {
                Intent fb = new Intent(Intent.ACTION_GET_CONTENT);
                fb.addCategory(Intent.CATEGORY_OPENABLE);
                fb.setType("video/*");
                startActivityForResult(Intent.createChooser(fb, "Video App Chunein"), REQ_PICK_MEDIA);
            } catch (Throwable ignored) {
                Toast.makeText(this, "Gallery open nahi ho payi", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openAudioAppsPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_PICK, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
            if (pick.resolveActivity(getPackageManager()) != null) {
                startActivityForResult(Intent.createChooser(pick, "Audio / Music App Chunein"), REQ_PICK_MEDIA);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            Intent get = new Intent(Intent.ACTION_GET_CONTENT);
            get.addCategory(Intent.CATEGORY_OPENABLE);
            get.setType("audio/*");
            startActivityForResult(Intent.createChooser(get, "Audio / Music App Chunein"), REQ_PICK_MEDIA);
        } catch (Throwable t) {
            Toast.makeText(this, "Audio app nahi mila", Toast.LENGTH_SHORT).show();
        }
    }

    private void openFileManagerHome(String mime, String[] extraMimes) {
        PackageManager pm = getPackageManager();
        String[] fmPkgs = new String[]{
            "com.mi.android.globalFileexplorer",
            "com.android.fileexplorer",
            "com.google.android.apps.nbu.files"
        };
        for (String pkg : fmPkgs) {
            try {
                Intent fm = new Intent(Intent.ACTION_GET_CONTENT);
                fm.addCategory(Intent.CATEGORY_OPENABLE);
                fm.setType(mime);
                if (extraMimes != null && extraMimes.length > 0) {
                    fm.putExtra(Intent.EXTRA_MIME_TYPES, extraMimes);
                }
                fm.setPackage(pkg);
                if (fm.resolveActivity(pm) != null) {
                    startActivityForResult(fm, REQ_PICK_MEDIA);
                    return;
                }
            } catch (Throwable ignored) {}
        }

        try {
            Intent doc = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            doc.addCategory(Intent.CATEGORY_OPENABLE);
            doc.setType(mime);
            if (extraMimes != null && extraMimes.length > 0) {
                doc.putExtra(Intent.EXTRA_MIME_TYPES, extraMimes);
            }
            if (Build.VERSION.SDK_INT >= 26) {
                Uri homeUri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3A");
                doc.putExtra(DocumentsContract.EXTRA_INITIAL_URI, homeUri);
            }
            startActivityForResult(doc, REQ_PICK_MEDIA);
        } catch (Throwable t) {
            Toast.makeText(this, "File Manager open nahi ho paya", Toast.LENGTH_SHORT).show();
        }
    }

    private void scanFilesAndRender() {
        mediaList.clear();
        Set<String> seen = new HashSet<>();
        boolean includeAudio = MODE_TRIM.equals(mode);

        // 1. Scan MyTube folder directly (instant for newly downloaded files)
        File myTubeDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube");
        collectDirectFiles(myTubeDir, includeAudio, 0, seen);

        // 2. Scan MediaStore Video (and Audio for Trim/Ring) across the whole phone
        queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, false, seen);
        if (includeAudio) {
            queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, seen);
        }

        Collections.sort(mediaList, (a, b) -> Long.compare(b.modified, a.modified));

        listLayout.removeAllViews();
        if (mediaList.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("Koi media file nahi mili. Upar '+ Gallery / File Manager Se Chuno' par tap karein.");
            tv.setTextColor(Color.parseColor("#90A4AE"));
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(14), dp(36), dp(14), dp(14));
            listLayout.addView(tv);
            return;
        }

        int lim = Math.min(mediaList.size(), 60);
        for (int i = 0; i < lim; i++) {
            listLayout.addView(buildMediaCard(mediaList.get(i)));
        }
    }

    private void collectDirectFiles(File dir, boolean includeAudio, int depth, Set<String> seen) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || depth > 2 || mediaList.size() > 100) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f == null || f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                String dn = f.getName();
                if (".locker".equalsIgnoreCase(dn) || ".RecycleBin".equalsIgnoreCase(dn)) continue;
                collectDirectFiles(f, includeAudio, depth + 1, seen);
            } else if (f.isFile() && f.length() > 1024) {
                String low = f.getName().toLowerCase(Locale.US);
                boolean isVid = low.endsWith(".mp4") || low.endsWith(".mkv") || low.endsWith(".webm") || low.endsWith(".mov");
                boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav") || low.endsWith(".aac");
                if (isVid || (includeAudio && isAud)) {
                    String key = f.getName().toLowerCase(Locale.US) + "_" + f.length();
                    if (seen.add(key)) {
                        String fld = f.getParentFile() != null ? f.getParentFile().getName() : "MyTube";
                        mediaList.add(new MediaEntry(f.getName(), fld, f.length(), f.lastModified(), f, null, isAud));
                    }
                }
            }
        }
    }

    private void queryMediaStore(Uri contentUri, boolean isAudio, Set<String> seen) {
        String[] proj = new String[]{
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATA
        };
        try (Cursor c = getContentResolver().query(contentUri, proj, null, null, MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            if (c == null) return;
            int count = 0;
            while (c.moveToNext() && count < 60) {
                long id = c.getLong(0);
                String name = c.getString(1);
                long sz = c.getLong(2);
                long modSec = c.getLong(3);
                String dataPath = c.getString(4);
                if (name == null || name.startsWith(".") || sz <= 1024) continue;
                if (dataPath != null && (dataPath.contains("/.locker/") || dataPath.contains("/.RecycleBin/"))) continue;
                String key = name.toLowerCase(Locale.US) + "_" + sz;
                if (!seen.add(key)) continue;

                File f = (dataPath != null && !dataPath.isEmpty()) ? new File(dataPath) : null;
                String fld = (f != null && f.getParentFile() != null) ? f.getParentFile().getName() : (isAudio ? "Audio" : "Gallery");
                Uri itemUri = ContentUris.withAppendedId(contentUri, id);
                mediaList.add(new MediaEntry(name, fld, sz, modSec * 1000L, f, itemUri, isAudio));
                count++;
            }
        } catch (Throwable ignored) {}
    }

    private LinearLayout buildMediaCard(final MediaEntry item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1C2331"));
        bg.setCornerRadius(dp(9));
        card.setBackground(bg);
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cp.setMargins(0, 0, 0, dp(7));
        card.setLayoutParams(cp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView nm = new TextView(this);
        nm.setText((item.isAudio ? "♪ " : "▶ ") + item.name);
        nm.setTextColor(Color.WHITE);
        nm.setTextSize(13);
        nm.setMaxLines(2);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(nm);

        TextView meta = new TextView(this);
        meta.setText(item.folder + " • " + String.format(Locale.US, "%.1f MB", item.size / 1048576.0));
        meta.setTextColor(Color.parseColor("#90A4AE"));
        meta.setTextSize(11);
        col.addView(meta);
        card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        String actTxt = MODE_STATUS.equals(mode) ? "Cut 30s" : (MODE_MP3.equals(mode) ? "To MP3" : "Trim");
        String actHex = MODE_STATUS.equals(mode) ? "#1976D2" : (MODE_MP3.equals(mode) ? "#2E7D32" : "#7B1FA2");
        Button btn = makeBtn(actTxt, actHex);
        btn.setTextSize(11);
        btn.setPadding(dp(10), dp(4), dp(10), dp(4));
        btn.setOnClickListener(v -> openEntryForAction(item));
        card.addView(btn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));

        card.setOnClickListener(v -> openEntryForAction(item));
        return card;
    }

    private void openEntryForAction(final MediaEntry item) {
        if (item.file != null && item.file.exists() && item.file.canRead()) {
            handleSelectedFile(item.file, item.name, false);
        } else if (item.uri != null) {
            copyUriAndHandle(item.uri, item.name);
        } else {
            Toast.makeText(this, "File read nahi ho payi", Toast.LENGTH_SHORT).show();
        }
    }

    private void copyUriAndHandle(final Uri uri, final String dispName) {
        final AlertDialog dlg = showWorkingDialog("File load ho rahi hai...");
        worker.execute(() -> {
            File tmp = new File(getCacheDir(), "studio_in_" + System.currentTimeMillis() + "_" + dispName.replaceAll("[^a-zA-Z0-9._-]", "_"));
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
                if (fOk) handleSelectedFile(tmp, dispName, true);
                else Toast.makeText(this, "File read nahi ho payi", Toast.LENGTH_SHORT).show();
            });
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_MEDIA && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            String dispName = "media_" + System.currentTimeMillis() + (MODE_TRIM.equals(mode) ? ".mp3" : ".mp4");
            try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) dispName = c.getString(0);
            } catch (Throwable ignored) {}
            copyUriAndHandle(uri, dispName);
        }
    }

    private int getDurationSec(File f) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(f.getAbsolutePath());
            String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) return (int) Math.max(1L, Long.parseLong(d) / 1000L);
        } catch (Throwable ignored) {
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
        return 0;
    }

    private String fmtSec(int sec) {
        return String.format(Locale.US, "%02d:%02d", Math.max(0, sec) / 60, Math.max(0, sec) % 60);
    }

    private int parseTimeSec(String raw, int fallback) {
        try {
            String s = raw == null ? "" : raw.trim();
            if (s.isEmpty()) return fallback;
            if (s.contains(":")) {
                String[] parts = s.split(":");
                if (parts.length == 2) {
                    return Integer.parseInt(parts[0].trim()) * 60 + Integer.parseInt(parts[1].trim());
                } else if (parts.length == 3) {
                    return Integer.parseInt(parts[0].trim()) * 3600 + Integer.parseInt(parts[1].trim()) * 60 + Integer.parseInt(parts[2].trim());
                }
            }
            return Integer.parseInt(s);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private AlertDialog showWorkingDialog(String msg) {
        TextView tv = new TextView(this);
        tv.setText(msg);
        tv.setPadding(dp(20), dp(18), dp(20), dp(18));
        tv.setTextSize(14);
        AlertDialog d = new AlertDialog.Builder(this)
            .setTitle("Processing...")
            .setView(tv)
            .setCancelable(false)
            .create();
        d.show();
        return d;
    }

    private boolean runFfmpeg(List<String> args) {
        resolveFfmpegFallback();
        if (ffmpegBin == null || ffmpegBin.isEmpty() || !new File(ffmpegBin).exists()) return false;
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add(ffmpegBin);
            cmd.add("-y");
            cmd.add("-nostdin");
            cmd.add("-loglevel");
            cmd.add("error");
            cmd.addAll(args);

            ProcessBuilder pb = new ProcessBuilder(cmd);
            if (libDir != null && !libDir.isEmpty()) {
                String old = pb.environment().get("LD_LIBRARY_PATH");
                pb.environment().put("LD_LIBRARY_PATH", old == null || old.isEmpty() ? libDir : (libDir + ":" + old));
            }
            pb.redirectErrorStream(true);
            Process p = pb.start();
            try (InputStream is = p.getInputStream()) {
                byte[] buf = new byte[4096];
                while (is.read(buf) > 0) {}
            }
            return p.waitFor() == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private void handleSelectedFile(final File srcFile, final String dispName, final boolean deleteSrcAfter) {
        if (MODE_STATUS.equals(mode)) {
            int dur = getDurationSec(srcFile);
            int parts = dur > 0 ? Math.max(1, (int) Math.ceil(dur / 30.0)) : 0;
            String msg = dispName + (dur > 0 ? ("\nDuration: " + fmtSec(dur) + " (~" + parts + " WhatsApp Status clips)") : "")
                + "\n\nSabhi 30-second clips 'Download/MyTube/StatusClips' mein save honge.";
            new AlertDialog.Builder(this)
                .setTitle("30-Second Status Cutter")
                .setMessage(msg)
                .setPositiveButton("30s Clips Banao", (d, w) -> runStatusCut(srcFile, dispName, deleteSrcAfter))
                .setNegativeButton("Cancel", (d, w) -> { if (deleteSrcAfter) srcFile.delete(); })
                .show();
        } else if (MODE_MP3.equals(mode)) {
            String[] rates = new String[]{"320k High Quality MP3", "192k Standard MP3", "128k Light MP3"};
            final String[] vals = new String[]{"320k", "192k", "128k"};
            new AlertDialog.Builder(this)
                .setTitle("MP3 Quality Chunein: " + dispName)
                .setItems(rates, (d, which) -> runVideoToMp3(srcFile, dispName, vals[which], deleteSrcAfter))
                .setOnCancelListener(d -> { if (deleteSrcAfter) srcFile.delete(); })
                .show();
        } else {
            showTrimDialog(srcFile, dispName, deleteSrcAfter);
        }
    }

    private String cleanStem(String name) {
        int dot = name.lastIndexOf('.');
        String s = dot > 0 ? name.substring(0, dot) : name;
        s = s.replaceAll("[^a-zA-Z0-9_\\- ]", "_").trim();
        if (s.length() > 36) s = s.substring(0, 36);
        return s.isEmpty() ? "MyTube_Clip" : s;
    }

    private void runStatusCut(final File src, final String dispName, final boolean delAfter) {
        final AlertDialog dlg = showWorkingDialog("30-second WhatsApp Status clips ban rahe hain...");
        worker.execute(() -> {
            File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube/StatusClips");
            if (!outDir.exists()) outDir.mkdirs();
            String stem = cleanStem(dispName) + "_" + (System.currentTimeMillis() % 10000);
            String pattern = new File(outDir, stem + "_part%02d.mp4").getAbsolutePath();

            List<String> args = new ArrayList<>();
            Collections.addAll(args, "-i", src.getAbsolutePath(), "-c", "copy", "-map", "0", "-f", "segment", "-segment_time", "30", "-reset_timestamps", "1", pattern);
            boolean ok = runFfmpeg(args);
            if (!ok) {
                List<String> fb = new ArrayList<>();
                Collections.addAll(fb, "-i", src.getAbsolutePath(), "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", "-f", "segment", "-segment_time", "30", "-reset_timestamps", "1", pattern);
                ok = runFfmpeg(fb);
            }

            List<String> created = new ArrayList<>();
            File[] arr = outDir.listFiles();
            if (arr != null) {
                for (File f : arr) {
                    if (f != null && f.getName().startsWith(stem + "_part") && f.length() > 0) {
                        created.add(f.getAbsolutePath());
                    }
                }
            }
            if (!created.isEmpty()) {
                MediaScannerConnection.scanFile(this, created.toArray(new String[0]), null, null);
            }
            if (delAfter) { try { src.delete(); } catch (Throwable ignored) {} }
            final int count = created.size();
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (count > 0) {
                    new AlertDialog.Builder(this)
                        .setTitle("Status Clips Ready!")
                        .setMessage(count + " clips 'Download/MyTube/StatusClips' aur Gallery mein save ho gaye hain!")
                        .setPositiveButton("OK", null)
                        .show();
                } else {
                    Toast.makeText(this, "Status cut fail ho gaya", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void runVideoToMp3(final File src, final String dispName, final String bitrate, final boolean delAfter) {
        final AlertDialog dlg = showWorkingDialog("Video ko MP3 (" + bitrate + ") mein badal rahe hain...");
        worker.execute(() -> {
            File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube/MP3");
            if (!outDir.exists()) outDir.mkdirs();
            String stem = cleanStem(dispName);
            File out = new File(outDir, stem + ".mp3");
            int n = 1;
            while (out.exists()) { out = new File(outDir, stem + "_" + n + ".mp3"); n++; }

            List<String> args = new ArrayList<>();
            Collections.addAll(args, "-i", src.getAbsolutePath(), "-vn", "-c:a", "libmp3lame", "-b:a", bitrate, out.getAbsolutePath());
            boolean ok = runFfmpeg(args) && out.exists() && out.length() > 1024;
            if (ok) {
                MediaScannerConnection.scanFile(this, new String[]{out.getAbsolutePath()}, new String[]{"audio/mpeg"}, null);
            } else {
                try { if (out.exists()) out.delete(); } catch (Throwable ignored) {}
            }
            if (delAfter) { try { src.delete(); } catch (Throwable ignored) {} }
            final File finalOut = out;
            final boolean fOk = ok;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (fOk) {
                    Toast.makeText(this, "Saved: MyTube/MP3/" + finalOut.getName(), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "MP3 conversion fail ho gaya", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void showTrimDialog(final File src, final String dispName, final boolean delAfter) {
        final int dur = getDurationSec(src);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(10), dp(18), dp(6));

        TextView info = new TextView(this);
        info.setText(dispName + (dur > 0 ? ("\nTotal Length: " + fmtSec(dur) + " (" + dur + " sec)") : ""));
        info.setPadding(0, 0, 0, dp(10));
        box.addView(info);

        final EditText startEt = new EditText(this);
        startEt.setHint("Start Time (e.g. 00:00 ya 10)");
        startEt.setText("00:00");
        startEt.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(startEt);

        final EditText endEt = new EditText(this);
        int defEnd = dur > 0 ? Math.min(30, dur) : 30;
        endEt.setHint("End Time (e.g. 00:30 ya 45)");
        endEt.setText(fmtSec(defEnd));
        endEt.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(endEt);

        new AlertDialog.Builder(this)
            .setTitle("Trim / Ringtone Maker")
            .setView(box)
            .setPositiveButton("Cut & Save", (d, w) -> {
                int s = parseTimeSec(startEt.getText().toString(), 0);
                int e = parseTimeSec(endEt.getText().toString(), defEnd);
                if (e <= s) {
                    Toast.makeText(this, "End time Start time se bada hona chahiye", Toast.LENGTH_SHORT).show();
                    if (delAfter) src.delete();
                    return;
                }
                runTrim(src, dispName, s, e, delAfter);
            })
            .setNegativeButton("Cancel", (d, w) -> { if (delAfter) src.delete(); })
            .show();
    }

    private void runTrim(final File src, final String dispName, final int startSec, final int endSec, final boolean delAfter) {
        final AlertDialog dlg = showWorkingDialog("Clip cut ho raha hai (" + fmtSec(startSec) + " - " + fmtSec(endSec) + ")...");
        worker.execute(() -> {
            String low = dispName.toLowerCase(Locale.US);
            boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav") || low.endsWith(".aac");
            String ext = isAud ? ".mp3" : ".mp4";
            File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), isAud ? "MyTube/MP3" : "MyTube/Video");
            if (!outDir.exists()) outDir.mkdirs();
            String stem = cleanStem(dispName) + "_cut";
            File out = new File(outDir, stem + ext);
            int n = 1;
            while (out.exists()) { out = new File(outDir, stem + "_" + n + ext); n++; }

            int len = Math.max(1, endSec - startSec);
            List<String> args = new ArrayList<>();
            if (isAud) {
                Collections.addAll(args, "-ss", String.valueOf(startSec), "-i", src.getAbsolutePath(), "-t", String.valueOf(len), "-c:a", "libmp3lame", "-b:a", "320k", out.getAbsolutePath());
            } else {
                Collections.addAll(args, "-ss", String.valueOf(startSec), "-i", src.getAbsolutePath(), "-t", String.valueOf(len), "-c", "copy", out.getAbsolutePath());
            }
            boolean ok = runFfmpeg(args) && out.exists() && out.length() > 1024;
            if (!ok && !isAud) {
                List<String> fb = new ArrayList<>();
                Collections.addAll(fb, "-ss", String.valueOf(startSec), "-i", src.getAbsolutePath(), "-t", String.valueOf(len), "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", out.getAbsolutePath());
                ok = runFfmpeg(fb) && out.exists() && out.length() > 1024;
            }
            if (ok) {
                MediaScannerConnection.scanFile(this, new String[]{out.getAbsolutePath()}, null, null);
            } else {
                try { if (out.exists()) out.delete(); } catch (Throwable ignored) {}
            }
            if (delAfter) { try { src.delete(); } catch (Throwable ignored) {} }
            final File finalOut = out;
            final boolean fOk = ok;
            mainHandler.post(() -> {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (fOk) Toast.makeText(this, "Saved: " + finalOut.getName(), Toast.LENGTH_LONG).show();
                else Toast.makeText(this, "Trim fail ho gaya", Toast.LENGTH_LONG).show();
            });
        });
    }
}
