package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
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

    private static final String FILTER_AUDIO = "audio";
    private static final String FILTER_VIDEO = "video";
    private static final String FILTER_ALL = "all";

    private static final int REQ_PICK_MEDIA = 8851;
    private static final int REQ_MEDIA_PERMS = 8852;

    private static final String PREF_SESSION = "mytube_media_tools_session_v1";
    private static final String K_MODE = "mode";
    private static final String K_TRIM_FILTER = "trim_filter";
    private static final String K_SEARCH = "search_query";
    private static final String K_EDIT_ACTIVE = "edit_active";
    private static final String K_EDIT_MODE = "edit_mode";
    private static final String K_EDIT_PATH = "edit_path";
    private static final String K_EDIT_NAME = "edit_name";
    private static final String K_EDIT_DEL = "edit_del_after";
    private static final String K_TRIM_START = "trim_start";
    private static final String K_TRIM_END = "trim_end";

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
    private String trimFilter = FILTER_AUDIO;
    private String searchQuery = "";
    private String ffmpegBin = "";
    private String libDir = "";

    private Button tabStatus, tabMp3, tabTrim;
    private LinearLayout filterRow;
    private Button fltAudio, fltVideo, fltAll;
    private Button permBtn;
    private EditText searchEt;
    private TextView descTv, countTv;
    private LinearLayout listLayout;
    private AlertDialog activeEditDialog = null;

    private final List<MediaEntry> mediaList = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService scanPool = Executors.newSingleThreadExecutor();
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
        pickGalleryBtn.setOnClickListener(v -> openDirectNativeChooser());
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
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim() : "";
                sp().edit().putString(K_SEARCH, searchQuery).apply();
                renderFilteredList();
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

        ScrollView sv = new ScrollView(this);
        listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(0, dp(2), 0, dp(10));
        sv.addView(listLayout);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> confirmExitMediaTools());
        root.addView(closeBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        setContentView(root);
        requestMediaPermissions(false);
        switchMode(mode);

        // Restore last active editing dialog if user left accidentally without clicking Exit
        mainHandler.postDelayed(this::restoreActiveEditIfAny, 250L);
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
            if (activeEditDialog != null && activeEditDialog.isShowing()) {
                activeEditDialog.dismiss();
            }
        } catch (Throwable ignored) {}
        try { worker.shutdownNow(); } catch (Throwable ignored) {}
        try { scanPool.shutdownNow(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private void confirmExitMediaTools() {
        boolean hasEdit = sp().getBoolean(K_EDIT_ACTIVE, false);
        String msg = hasEdit
            ? "Aapki editing abhi chalu hai.\n\n'Exit' dabane par hi Media Tools poori tarah band hoga aur last editing hat jayegi."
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

    private void saveActiveEditSession(String editMode, File srcFile, String dispName, boolean delAfter, String startTxt, String endTxt) {
        sp().edit()
            .putBoolean(K_EDIT_ACTIVE, true)
            .putString(K_EDIT_MODE, editMode)
            .putString(K_EDIT_PATH, srcFile.getAbsolutePath())
            .putString(K_EDIT_NAME, dispName)
            .putBoolean(K_EDIT_DEL, delAfter)
            .putString(K_TRIM_START, startTxt != null ? startTxt : "00:00")
            .putString(K_TRIM_END, endTxt != null ? endTxt : "00:30")
            .apply();
    }

    private void clearActiveEditSession(boolean deleteTempIfNeeded) {
        SharedPreferences p = sp();
        if (deleteTempIfNeeded && p.getBoolean(K_EDIT_DEL, false)) {
            String path = p.getString(K_EDIT_PATH, "");
            if (path != null && !path.isEmpty()) {
                try {
                    File f = new File(path);
                    if (f.exists() && f.getAbsolutePath().startsWith(getCacheDir().getAbsolutePath())) {
                        f.delete();
                    }
                } catch (Throwable ignored) {}
            }
        }
        p.edit()
            .putBoolean(K_EDIT_ACTIVE, false)
            .remove(K_EDIT_MODE)
            .remove(K_EDIT_PATH)
            .remove(K_EDIT_NAME)
            .remove(K_EDIT_DEL)
            .remove(K_TRIM_START)
            .remove(K_TRIM_END)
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
        String savedStart = p.getString(K_TRIM_START, "00:00");
        String savedEnd = p.getString(K_TRIM_END, "");
        if (path == null || path.isEmpty()) {
            clearActiveEditSession(false);
            return;
        }
        File f = new File(path);
        if (!f.exists() || f.length() == 0) {
            clearActiveEditSession(false);
            return;
        }
        if (!emode.equals(mode)) {
            switchMode(emode);
        }
        Toast.makeText(this, "Last editing wapis chalu ho gayi!", Toast.LENGTH_SHORT).show();
        handleSelectedFile(f, name.isEmpty() ? f.getName() : name, delAfter, savedStart, savedEnd);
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
        if (permBtn != null) {
            permBtn.setVisibility(hasAllMediaPerms() ? View.GONE : View.VISIBLE);
        }
    }

    private void requestMediaPermissions(boolean openSettingsIfBlocked) {
        if (Build.VERSION.SDK_INT < 23) {
            updatePermBanner();
            return;
        }
        if (hasAllMediaPerms()) {
            updatePermBanner();
            return;
        }
        String[] perms = Build.VERSION.SDK_INT >= 33
            ? new String[]{"android.permission.READ_MEDIA_AUDIO", "android.permission.READ_MEDIA_VIDEO"}
            : new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
        try {
            requestPermissions(perms, REQ_MEDIA_PERMS);
        } catch (Throwable t) {
            if (openSettingsIfBlocked) {
                try {
                    Intent s = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                    startActivity(s);
                } catch (Throwable ignored) {}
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
            if (!hasAllMediaPerms()) {
                Toast.makeText(this, "Sabhi audio/video dekhne ke liye Music & Audio / Photos & Videos permission allow karein", Toast.LENGTH_LONG).show();
            }
        }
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
        sp().edit().putString(K_MODE, m).apply();
        setBtnHex(tabStatus, MODE_STATUS.equals(m) ? "#1976D2" : "#1C2331");
        setBtnHex(tabMp3, MODE_MP3.equals(m) ? "#2E7D32" : "#1C2331");
        setBtnHex(tabTrim, MODE_TRIM.equals(m) ? "#7B1FA2" : "#1C2331");

        filterRow.setVisibility(MODE_TRIM.equals(m) ? View.VISIBLE : View.GONE);
        updateFilterButtons();

        if (MODE_STATUS.equals(m)) {
            descTv.setText("Lambe video ko 1 tap mein 30-30 second ke WhatsApp Status clips mein kaatein.");
        } else if (MODE_MP3.equals(m)) {
            descTv.setText("Kisi bhi local ya downloaded video ko turant MP3 gaane mein badlein.");
        } else {
            descTv.setText("Poore mobile ke Audio ya Video ka pasandida hissa cut karke Ringtone/Clip banayein.");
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

    // Directly opens native Android bottom sheet (Gallery, Photos, File Manager / Audio Apps) without extra AlertDialog
    private void openDirectNativeChooser() {
        try {
            if (MODE_TRIM.equals(mode) && FILTER_AUDIO.equals(trimFilter)) {
                Intent getAud = new Intent(Intent.ACTION_GET_CONTENT);
                getAud.addCategory(Intent.CATEGORY_OPENABLE);
                getAud.setType("audio/*");
                Intent pickAud = new Intent(Intent.ACTION_PICK, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
                Intent chooser = Intent.createChooser(getAud, "Audio App / File Manager Chunein");
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{pickAud});
                startActivityForResult(chooser, REQ_PICK_MEDIA);
            } else if (MODE_TRIM.equals(mode) && FILTER_ALL.equals(trimFilter)) {
                Intent getAny = new Intent(Intent.ACTION_GET_CONTENT);
                getAny.addCategory(Intent.CATEGORY_OPENABLE);
                getAny.setType("*/*");
                getAny.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"});
                Intent pickVid = new Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
                pickVid.setType("video/*");
                Intent chooser = Intent.createChooser(getAny, "Gallery / Audio / File Manager Chunein");
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{pickVid});
                startActivityForResult(chooser, REQ_PICK_MEDIA);
            } else {
                Intent pickVid = new Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
                pickVid.setType("video/*");
                startActivityForResult(Intent.createChooser(pickVid, "Gallery / File Manager Chunein"), REQ_PICK_MEDIA);
            }
        } catch (Throwable t) {
            try {
                Intent fb = new Intent(Intent.ACTION_GET_CONTENT);
                fb.addCategory(Intent.CATEGORY_OPENABLE);
                fb.setType(MODE_TRIM.equals(mode) ? "*/*" : "video/*");
                startActivityForResult(Intent.createChooser(fb, "File Chunein"), REQ_PICK_MEDIA);
            } catch (Throwable ignored) {
                Toast.makeText(this, "Picker open nahi ho paya", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void scanFilesAndRender() {
        countTv.setText("Files scan ho rahi hain...");
        final boolean includeAudio = MODE_TRIM.equals(mode);
        scanPool.execute(() -> {
            List<MediaEntry> found = new ArrayList<>();
            Set<String> seen = new HashSet<>();

            // 1. MediaStore full phone scan (up to 500 Audio + 300 Video)
            if (includeAudio) {
                queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, seen, found, 500);
            }
            queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, false, seen, found, 300);

            // 2. Direct folder scan for files MediaStore hasn't indexed yet
            File extRoot = Environment.getExternalStorageDirectory();
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File[] dirs = new File[]{
                new File(dl, "MyTube"),
                dl,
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
                if (d != null && d.exists() && d.isDirectory()) {
                    collectDirectFiles(d, includeAudio, 0, seen, found);
                }
            }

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
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATA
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

    private void renderFilteredList() {
        listLayout.removeAllViews();
        String q = searchQuery.toLowerCase(Locale.US);
        int audCount = 0;
        int vidCount = 0;
        List<MediaEntry> shown = new ArrayList<>();

        for (MediaEntry it : mediaList) {
            if (it.isAudio) audCount++; else vidCount++;
            if (MODE_TRIM.equals(mode)) {
                if (FILTER_AUDIO.equals(trimFilter) && !it.isAudio) continue;
                if (FILTER_VIDEO.equals(trimFilter) && it.isAudio) continue;
            } else {
                if (it.isAudio) continue;
            }
            if (!q.isEmpty()) {
                if (!it.name.toLowerCase(Locale.US).contains(q) && !it.folder.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
            }
            shown.add(it);
        }

        if (MODE_TRIM.equals(mode)) {
            fltAudio.setText("Audio (" + audCount + ")");
            fltVideo.setText("Video (" + vidCount + ")");
            fltAll.setText("Sabhi (" + (audCount + vidCount) + ")");
        }

        if (shown.isEmpty()) {
            countTv.setText("0 files mili");
            TextView tv = new TextView(this);
            tv.setText(hasAllMediaPerms()
                ? "Koi media file nahi mili. Upar '+ Gallery / File Manager Se Chuno' par tap karein."
                : "Poore phone ki files dekhne ke liye upar laal 'Permission Allow Karo' button dabayein.");
            tv.setTextColor(Color.parseColor("#90A4AE"));
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(14), dp(36), dp(14), dp(14));
            listLayout.addView(tv);
            return;
        }

        int lim = Math.min(shown.size(), 150);
        countTv.setText("Total " + shown.size() + " files mili" + (shown.size() > lim ? (" (top " + lim + " dikh rahi hain, search se aur dhundhein)") : ""));
        for (int i = 0; i < lim; i++) {
            listLayout.addView(buildMediaCard(shown.get(i)));
        }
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

        String szTxt = item.size < 1048576L
            ? String.format(Locale.US, "%.0f KB", item.size / 1024.0)
            : String.format(Locale.US, "%.1f MB", item.size / 1048576.0);
        TextView meta = new TextView(this);
        meta.setText(item.folder + " • " + szTxt);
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
            handleSelectedFile(item.file, item.name, false, null, null);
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
                if (fOk) handleSelectedFile(tmp, dispName, true, null, null);
                else Toast.makeText(this, "File read nahi ho payi", Toast.LENGTH_SHORT).show();
            });
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_MEDIA && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            String dispName = "media_" + System.currentTimeMillis() + (MODE_TRIM.equals(mode) && FILTER_AUDIO.equals(trimFilter) ? ".mp3" : ".mp4");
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

    private void handleSelectedFile(final File srcFile, final String dispName, final boolean deleteSrcAfter, String savedStart, String savedEnd) {
        try {
            if (activeEditDialog != null && activeEditDialog.isShowing()) {
                activeEditDialog.dismiss();
            }
        } catch (Throwable ignored) {}

        if (MODE_STATUS.equals(mode)) {
            saveActiveEditSession(MODE_STATUS, srcFile, dispName, deleteSrcAfter, "", "");
            int dur = getDurationSec(srcFile);
            int parts = dur > 0 ? Math.max(1, (int) Math.ceil(dur / 30.0)) : 0;
            String msg = dispName + (dur > 0 ? ("\nDuration: " + fmtSec(dur) + " (~" + parts + " WhatsApp Status clips)") : "")
                + "\n\nSabhi 30-second clips 'Download/MyTube/StatusClips' mein save honge.";
            activeEditDialog = new AlertDialog.Builder(this)
                .setTitle("30-Second Status Cutter")
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton("30s Clips Banao", (d, w) -> {
                    clearActiveEditSession(false);
                    runStatusCut(srcFile, dispName, deleteSrcAfter);
                })
                .setNegativeButton("Band Karo", (d, w) -> {
                    clearActiveEditSession(true);
                })
                .create();
            activeEditDialog.show();
        } else if (MODE_MP3.equals(mode)) {
            saveActiveEditSession(MODE_MP3, srcFile, dispName, deleteSrcAfter, "", "");
            String[] rates = new String[]{"320k High Quality MP3", "192k Standard MP3", "128k Light MP3"};
            final String[] vals = new String[]{"320k", "192k", "128k"};
            activeEditDialog = new AlertDialog.Builder(this)
                .setTitle("MP3 Quality Chunein: " + dispName)
                .setCancelable(false)
                .setItems(rates, (d, which) -> {
                    clearActiveEditSession(false);
                    runVideoToMp3(srcFile, dispName, vals[which], deleteSrcAfter);
                })
                .setNegativeButton("Band Karo", (d, w) -> clearActiveEditSession(true))
                .create();
            activeEditDialog.show();
        } else {
            showTrimDialog(srcFile, dispName, deleteSrcAfter, savedStart, savedEnd);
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

    private void showTrimDialog(final File src, final String dispName, final boolean delAfter, String savedStart, String savedEnd) {
        final int dur = getDurationSec(src);
        int defEnd = dur > 0 ? Math.min(30, dur) : 30;
        String initStart = (savedStart != null && !savedStart.isEmpty()) ? savedStart : "00:00";
        String initEnd = (savedEnd != null && !savedEnd.isEmpty()) ? savedEnd : fmtSec(defEnd);
        saveActiveEditSession(MODE_TRIM, src, dispName, delAfter, initStart, initEnd);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(10), dp(18), dp(6));

        TextView info = new TextView(this);
        info.setText(dispName + (dur > 0 ? ("\nTotal Length: " + fmtSec(dur) + " (" + dur + " sec)") : ""));
        info.setPadding(0, 0, 0, dp(10));
        box.addView(info);

        final EditText startEt = new EditText(this);
        startEt.setHint("Start Time (e.g. 00:00 ya 10)");
        startEt.setText(initStart);
        startEt.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(startEt);

        final EditText endEt = new EditText(this);
        endEt.setHint("End Time (e.g. 00:30 ya 45)");
        endEt.setText(initEnd);
        endEt.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(endEt);

        TextWatcher tw = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                sp().edit()
                    .putString(K_TRIM_START, startEt.getText().toString())
                    .putString(K_TRIM_END, endEt.getText().toString())
                    .apply();
            }
        };
        startEt.addTextChangedListener(tw);
        endEt.addTextChangedListener(tw);

        activeEditDialog = new AlertDialog.Builder(this)
            .setTitle("Trim / Ringtone Maker")
            .setView(box)
            .setCancelable(false)
            .setPositiveButton("Cut & Save", (d, w) -> {
                int s = parseTimeSec(startEt.getText().toString(), 0);
                int e = parseTimeSec(endEt.getText().toString(), defEnd);
                if (e <= s) {
                    Toast.makeText(this, "End time Start time se bada hona chahiye", Toast.LENGTH_SHORT).show();
                    showTrimDialog(src, dispName, delAfter, startEt.getText().toString(), endEt.getText().toString());
                    return;
                }
                clearActiveEditSession(false);
                runTrim(src, dispName, s, e, delAfter);
            })
            .setNegativeButton("Band Karo", (d, w) -> clearActiveEditSession(true))
            .create();
        activeEditDialog.show();
    }

    private void runTrim(final File src, final String dispName, final int startSec, final int endSec, final boolean delAfter) {
        final AlertDialog dlg = showWorkingDialog("Clip cut ho raha hai (" + fmtSec(startSec) + " - " + fmtSec(endSec) + ")...");
        worker.execute(() -> {
            String low = dispName.toLowerCase(Locale.US);
            boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav") || low.endsWith(".aac")
                || low.endsWith(".ogg") || low.endsWith(".opus") || low.endsWith(".flac") || low.endsWith(".amr");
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
