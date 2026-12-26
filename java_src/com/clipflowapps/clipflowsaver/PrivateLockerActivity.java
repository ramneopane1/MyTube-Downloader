package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentUris;
import android.content.Context;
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
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.ViewGroup;
import android.widget.Button;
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
import java.io.InputStream;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PrivateLockerActivity extends Activity {
    private static final String PREF_LOCKER = "mytube_private_locker_v1";
    private static final String KEY_PIN_HASH = "pin_sha256";
    private static final int REQ_PICK_FILE = 8821;
    public static final int REQ_DELETE_ORIG = 8822;

    private static class LockedItem {
        final File file;
        final String origName;
        final String origPath;
        final String type;
        final String mime;
        final long size;
        final long lockedAt;

        LockedItem(File f, String name, String oPath, String t, String m, long ts) {
            file = f;
            origName = name;
            origPath = oPath;
            type = t;
            mime = m;
            size = f.length();
            lockedAt = ts;
        }
    }

    private LinearLayout rootContainer;
    private LinearLayout listLayout;
    private TextView infoTxt;
    private final List<LockedItem> lockedItems = new ArrayList<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private String enteredPin = "";
    private String firstSetupPin = "";
    private boolean changingPin = false;
    private boolean isVaultUnlockedV92 = false;
    private boolean vaultSelectMode = false;
    private final java.util.LinkedHashSet<String> selectedVaultNames = new java.util.LinkedHashSet<>();
    private LinearLayout vaultHeadBar;
    private LinearLayout vaultSelBar;
    private TextView tvVaultSelCount;
    private Button btnVaultSelAll;
    private LinearLayout vaultMultiBar;
    private Button vaultExitBtn;
    private TextView pinTitleTv, pinDotsTv, pinHintTv;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static final String KEY_WRAPPED_MK = "wrapped_mk_v2";
    private static final byte[] VAULT_MAGIC = new byte[]{'M', 'T', 'V', '2'};
    private static volatile byte[] sMasterKey = null;

    public static File getLockerDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "vault_secure");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static File getLegacyLockerDir() {
        File base = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube");
        return new File(base, ".locker");
    }

    private static byte[] derivePinKey(String pin) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return md.digest(("mytube_aes256_v2_" + pin).getBytes("UTF-8"));
    }

    private static void wrapAndSaveMasterKey(Context ctx, byte[] mk, String pin) {
        try {
            byte[] iv = new byte[16];
            new java.security.SecureRandom().nextBytes(iv);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(derivePinKey(pin), "AES"), new javax.crypto.spec.IvParameterSpec(iv));
            byte[] enc = c.doFinal(mk);
            byte[] combined = new byte[iv.length + enc.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(enc, 0, combined, iv.length, enc.length);
            String b64 = android.util.Base64.encodeToString(combined, android.util.Base64.NO_WRAP);
            ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE).edit().putString(KEY_WRAPPED_MK, b64).apply();
        } catch (Throwable ignored) {}
    }

    private static byte[] unwrapOrCreateMasterKey(Context ctx, String pin) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE);
            String b64 = sp.getString(KEY_WRAPPED_MK, "");
            if (b64 != null && !b64.isEmpty()) {
                byte[] combined = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP);
                if (combined.length == 48) {
                    byte[] iv = java.util.Arrays.copyOfRange(combined, 0, 16);
                    byte[] enc = java.util.Arrays.copyOfRange(combined, 16, 48);
                    javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
                    c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(derivePinKey(pin), "AES"), new javax.crypto.spec.IvParameterSpec(iv));
                    return c.doFinal(enc);
                }
            }
            byte[] mk = new byte[32];
            new java.security.SecureRandom().nextBytes(mk);
            wrapAndSaveMasterKey(ctx, mk, pin);
            return mk;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void wipeMasterKey() {
        byte[] k = sMasterKey;
        sMasterKey = null;
        if (k != null) java.util.Arrays.fill(k, (byte) 0);
    }

    private static boolean isEncryptedVaultFile(File f) {
        if (f == null || !f.exists() || f.length() < 20) return false;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] hdr = new byte[4];
            if (in.read(hdr) == 4) {
                return hdr[0] == VAULT_MAGIC[0] && hdr[1] == VAULT_MAGIC[1] && hdr[2] == VAULT_MAGIC[2] && hdr[3] == VAULT_MAGIC[3];
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean encryptStreamToVault(InputStream in, File dst, byte[] key) {
        if (in == null || dst == null || key == null || key.length != 32) return false;
        try (FileOutputStream fos = new FileOutputStream(dst)) {
            byte[] iv = new byte[16];
            new java.security.SecureRandom().nextBytes(iv);
            fos.write(VAULT_MAGIC);
            fos.write(iv);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
            try (javax.crypto.CipherOutputStream cos = new javax.crypto.CipherOutputStream(fos, c)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) cos.write(buf, 0, n);
            }
            return dst.exists() && dst.length() > 20;
        } catch (Throwable t) {
            try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
            return false;
        }
    }

    private static boolean decryptVaultToFile(File src, File dst, byte[] key) {
        if (src == null || !src.exists() || dst == null) return false;
        if (!isEncryptedVaultFile(src)) {
            try (FileInputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return dst.exists() && dst.length() > 0;
            } catch (Throwable t) {
                try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
                return false;
            }
        }
        if (key == null || key.length != 32) return false;
        try (FileInputStream fis = new FileInputStream(src); FileOutputStream fos = new FileOutputStream(dst)) {
            byte[] hdr = new byte[4];
            byte[] iv = new byte[16];
            if (fis.read(hdr) != 4 || fis.read(iv) != 16) return false;
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
            try (javax.crypto.CipherInputStream cis = new javax.crypto.CipherInputStream(fis, c)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = cis.read(buf)) > 0) fos.write(buf, 0, n);
            }
            return dst.exists() && dst.length() > 0;
        } catch (Throwable t) {
            try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
            return false;
        }
    }

    private static void cleanVaultTempFiles(Context ctx) {
        if (ctx == null) return;
        try {
            File[] fs = ctx.getCacheDir().listFiles();
            if (fs == null) return;
            for (File f : fs) {
                if (f != null && f.isFile() && f.getName().startsWith("vplay_")) {
                    try { f.delete(); } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    private static String[] classifyExt(String name) {
        String low = name.toLowerCase(Locale.US);
        if (low.endsWith(".mp4") || low.endsWith(".mkv") || low.endsWith(".webm") || low.endsWith(".mov")) {
            return new String[]{"video", "video/mp4"};
        } else if (low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".opus") || low.endsWith(".wav") || low.endsWith(".aac")) {
            return new String[]{"audio", low.endsWith(".mp3") ? "audio/mpeg" : "audio/*"};
        } else if (low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp")) {
            return new String[]{"photo", "image/*"};
        } else if (low.endsWith(".pdf")) {
            return new String[]{"pdf", "application/pdf"};
        }
        return new String[]{"file", "*/*"};
    }

    public static java.util.Set<String> getLockedFileNamesSnapshot(Context ctx) {
        java.util.Set<String> out = new java.util.HashSet<>();
        if (ctx == null) return out;
        try {
            File dir = getLockerDir(ctx);
            SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE);
            java.util.Map<String, ?> all = sp.getAll();
            for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
                String k = e.getKey();
                if (k == null || !k.startsWith("item_") || !(e.getValue() instanceof String)) continue;
                String vName = k.substring(5);
                File vf = new File(dir, vName);
                if (!vf.exists() || !vf.isFile()) continue;
                try {
                    JSONObject m = new JSONObject((String) e.getValue());
                    String on = m.optString("origName", "").trim();
                    String op = m.optString("origPath", "").trim();
                    if (!on.isEmpty()) {
                        out.add(on.toLowerCase(java.util.Locale.US));
                    }
                    if (!op.isEmpty()) {
                        String norm = op.startsWith("/sdcard/")
                            ? ("/storage/emulated/0/" + op.substring(8))
                            : op;
                        out.add(norm.toLowerCase(java.util.Locale.US));
                        int slash = norm.lastIndexOf('/');
                        if (slash >= 0 && slash < norm.length() - 1) {
                            out.add(norm.substring(slash + 1).toLowerCase(java.util.Locale.US));
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static boolean isFileHiddenByLocker(java.util.Set<String> lockedKeys, java.util.Set<String> lockedNames, File f) {
        if (f == null) return true;
        String nm = f.getName();
        if (nm != null) {
            String low = nm.toLowerCase(java.util.Locale.US);
            if (low.startsWith("vplay_") || low.endsWith(".vault")) return true;
            if (lockedNames != null && lockedNames.contains(low)) return true;
        }
        String p = f.getAbsolutePath();
        if (p != null) {
            String pl = p.toLowerCase(java.util.Locale.US);
            if (pl.contains("/vault_secure/") || pl.contains("/.locker/") || pl.contains("/.recyclebin/")) return true;
            String norm = pl.startsWith("/sdcard/") ? ("/storage/emulated/0/" + pl.substring(8)) : pl;
            if (lockedNames != null && lockedNames.contains(norm)) return true;
        }
        if (lockedKeys != null && !lockedKeys.isEmpty() && matchesLockedKeys(lockedKeys, f, false)) {
            return true;
        }
        return false;
    }

    private static Uri queryMediaStoreUriStatic(Context ctx, File file) {
        try {
            Uri base = MediaStore.Files.getContentUri("external");
            String[] proj = new String[]{MediaStore.Files.FileColumns._ID};
            String sel = MediaStore.MediaColumns.DATA + "=?";
            try (Cursor c = ctx.getContentResolver().query(base, proj, sel, new String[]{file.getAbsolutePath()}, null)) {
                if (c != null && c.moveToFirst()) {
                    return ContentUris.withAppendedId(base, c.getLong(0));
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean moveFileSafeStatic(Context ctx, File src, File dst) {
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
            Uri u = queryMediaStoreUriStatic(ctx, src);
            if (u != null) {
                try { ctx.getContentResolver().delete(u, null, null); } catch (Throwable ignored) {}
            }
        }
        return true;
    }

    public static String normalizeStoragePath(String p) {
        if (p == null) return "";
        String s = p.trim();
        if (s.startsWith("/sdcard/")) s = "/storage/emulated/0/" + s.substring(8);
        else if (s.startsWith("/mnt/sdcard/")) s = "/storage/emulated/0/" + s.substring(12);
        return s.toLowerCase(Locale.US);
    }

    public static java.util.Set<String> getLockedKeysSnapshot(Context ctx) {
        java.util.HashSet<String> keys = new java.util.HashSet<>();
        if (ctx == null) return keys;
        try {
            File dir = getLockerDir(ctx);
            SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE);
            java.util.Map<String, ?> all = sp.getAll();
            for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
                String k = e.getKey();
                if (k == null || !k.startsWith("item_") || !(e.getValue() instanceof String)) continue;
                String vName = k.substring(5);
                File vf = new File(dir, vName);
                if (!vf.exists() || vf.length() <= 0) continue;
                try {
                    JSONObject o = new JSONObject((String) e.getValue());
                    String op = o.optString("origPath", "");
                    String on = o.optString("origName", "");
                    long osz = o.optLong("origSize", -1L);
                    if (!op.isEmpty()) keys.add("p:" + normalizeStoragePath(op));
                    if (!on.isEmpty()) {
                        keys.add("n:" + on.trim().toLowerCase(Locale.US));
                        if (osz > 0) keys.add("ns:" + on.trim().toLowerCase(Locale.US) + ":" + osz);
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return keys;
    }

    public static boolean matchesLockedKeys(java.util.Set<String> keys, File f, boolean matchNameOnly) {
        if (keys == null || keys.isEmpty() || f == null) return false;
        if (keys.contains("p:" + normalizeStoragePath(f.getAbsolutePath()))) return true;
        String nl = f.getName().trim().toLowerCase(Locale.US);
        if (keys.contains("ns:" + nl + ":" + f.length())) return true;
        return matchNameOnly && keys.contains("n:" + nl);
    }

    private static Uri findTypedMediaStoreUri(Context ctx, File file) {
        if (ctx == null || file == null) return null;
        String abs = file.getAbsolutePath();
        String alt = abs.startsWith("/sdcard/") ? ("/storage/emulated/0/" + abs.substring(8)) : abs;
        Uri[] bases = {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Files.getContentUri("external")
        };
        for (Uri base : bases) {
            try (Cursor c = ctx.getContentResolver().query(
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

    public static void deleteOriginalFileCompletely(Context ctx, File src, Uri pickedUri) {
        if (ctx == null) return;
        Uri pendingSysDelUri = null;
        if (src != null && src.exists()) {
            boolean del = false;
            try { del = src.delete(); } catch (Throwable ignored) {}
            if (!del && src.exists()) {
                Uri typed = findTypedMediaStoreUri(ctx, src);
                if (typed != null) {
                    try {
                        if (ctx.getContentResolver().delete(typed, null, null) > 0) del = true;
                    } catch (Throwable t) {
                        pendingSysDelUri = typed;
                    }
                }
            }
            if (!del && src.exists()) {
                try {
                    new FileOutputStream(src).close();
                    src.delete();
                } catch (Throwable ignored) {}
            }
            if (src.exists() && pendingSysDelUri == null) {
                pendingSysDelUri = findTypedMediaStoreUri(ctx, src);
            }
        }
        if (pickedUri != null) {
            try { ctx.getContentResolver().delete(pickedUri, null, null); } catch (Throwable t) {
                if (pendingSysDelUri == null && "media".equals(pickedUri.getAuthority())) pendingSysDelUri = pickedUri;
            }
            try {
                if (Build.VERSION.SDK_INT >= 19 && DocumentsContract.isDocumentUri(ctx, pickedUri)) {
                    DocumentsContract.deleteDocument(ctx.getContentResolver(), pickedUri);
                }
            } catch (Throwable ignored) {}
        }
        if (src != null) {
            Uri leftover = queryMediaStoreUriStatic(ctx, src);
            if (leftover != null) {
                try { ctx.getContentResolver().delete(leftover, null, null); } catch (Throwable ignored) {}
            }
            try { MediaScannerConnection.scanFile(ctx, new String[]{src.getAbsolutePath()}, null, null); } catch (Throwable ignored) {}
        }
        if (pendingSysDelUri != null && Build.VERSION.SDK_INT >= 30 && ctx instanceof Activity) {
            final Activity a = (Activity) ctx;
            final Uri reqUri = pendingSysDelUri;
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    if (!a.isFinishing()) {
                        android.app.PendingIntent pi = MediaStore.createDeleteRequest(
                            a.getContentResolver(), Collections.singletonList(reqUri)
                        );
                        a.startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE_ORIG, null, 0, 0, 0);
                    }
                } catch (Throwable ignored) {}
            });
        }
    }

    private static void purgeDirMatches(android.content.Context ctx, java.io.File root, java.util.Set<String> targetNames, int depth) {
        if (root == null || !root.exists() || !root.isDirectory() || depth > 4) return;
        String rp = root.getAbsolutePath().toLowerCase(java.util.Locale.US);
        if (rp.contains("/.locker") || rp.contains("/vault_secure") || rp.contains("/.recyclebin")) return;
        java.io.File[] list = root.listFiles();
        if (list == null) return;
        for (java.io.File f : list) {
            if (f == null) continue;
            String fp = f.getAbsolutePath().toLowerCase(java.util.Locale.US);
            if (fp.contains("/.locker/") || fp.contains("/vault_secure/")) continue;
            if (f.isDirectory()) {
                String dn = f.getName().toLowerCase(java.util.Locale.US);
                if (".locker".equals(dn) || "vault_secure".equals(dn) || ".recyclebin".equals(dn)) continue;
                purgeDirMatches(ctx, f, targetNames, depth + 1);
            } else if (f.isFile()) {
                String fn = f.getName().trim().toLowerCase(java.util.Locale.US);
                boolean hit = targetNames.contains(fn);
                if (!hit && fn.startsWith(".trashed-")) {
                    for (String tn : targetNames) {
                        if (fn.endsWith("-" + tn)) { hit = true; break; }
                    }
                }
                if (hit) {
                    try { deleteOriginalFileCompletely(ctx, f, null); } catch (Throwable ignored) {}
                    try { MediaDeleteHelper.cleanStaleMediaStoreEntry(ctx, f); } catch (Throwable ignored) {}
                }
            }
        }
    }

    public static void purgeAllOutsideTraces(android.content.Context ctx, java.io.File src, String origName, String origPath, long origSize) {
        if (ctx == null) return;
        try {
            java.util.Set<String> targetNames = new java.util.HashSet<>();
            if (origName != null && !origName.trim().isEmpty()) {
                targetNames.add(origName.trim().toLowerCase(java.util.Locale.US));
            }
            if (src != null && src.getName() != null && !src.getName().trim().isEmpty()) {
                targetNames.add(src.getName().trim().toLowerCase(java.util.Locale.US));
            }
            String normOrig = (origPath != null && !origPath.trim().isEmpty())
                ? normalizeStoragePath(origPath.trim())
                : (src != null ? normalizeStoragePath(src.getAbsolutePath()) : "");

            if (src != null) {
                String sp = src.getAbsolutePath().toLowerCase(java.util.Locale.US);
                if (!sp.contains("/.locker/") && !sp.contains("/vault_secure/")) {
                    try { deleteOriginalFileCompletely(ctx, src, null); } catch (Throwable ignored) {}
                    try { MediaDeleteHelper.cleanStaleMediaStoreEntry(ctx, src); } catch (Throwable ignored) {}
                }
            }
            if (origPath != null && !origPath.trim().isEmpty()) {
                java.io.File opF = new java.io.File(origPath.trim());
                String opl = opF.getAbsolutePath().toLowerCase(java.util.Locale.US);
                if (!opl.contains("/.locker/") && !opl.contains("/vault_secure/")) {
                    try { if (opF.exists()) deleteOriginalFileCompletely(ctx, opF, null); } catch (Throwable ignored) {}
                    try { MediaDeleteHelper.cleanStaleMediaStoreEntry(ctx, opF); } catch (Throwable ignored) {}
                }
            }

            try {
                java.io.File dlBase = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "MyTube");
                java.io.File binDir = new java.io.File(dlBase, ".RecycleBin");
                android.content.SharedPreferences bsp = ctx.getSharedPreferences("mytube_recycle_bin_v1", android.content.Context.MODE_PRIVATE);
                android.content.SharedPreferences.Editor bed = bsp.edit();
                boolean binChanged = false;
                java.io.File[] bFiles = binDir.listFiles();
                if (bFiles != null) {
                    for (java.io.File bf : bFiles) {
                        if (bf == null || !bf.isFile() || ".nomedia".equals(bf.getName())) continue;
                        String bName = bf.getName();
                        String bLow = bName.toLowerCase(java.util.Locale.US);
                        boolean matchBin = false;
                        for (String tn : targetNames) {
                            if (bLow.equals(tn) || bLow.endsWith("__" + tn)) { matchBin = true; break; }
                        }
                        String rawJ = bsp.getString(bName, null);
                        if (!matchBin && rawJ != null) {
                            try {
                                org.json.JSONObject jo = new org.json.JSONObject(rawJ);
                                String joName = jo.optString("origName", "").trim().toLowerCase(java.util.Locale.US);
                                String joPath = jo.optString("origPath", "").trim();
                                if (!joName.isEmpty() && targetNames.contains(joName)) matchBin = true;
                                if (!joPath.isEmpty() && !normOrig.isEmpty() && normalizeStoragePath(joPath).equals(normOrig)) matchBin = true;
                            } catch (Throwable ignored) {}
                        }
                        if (matchBin) {
                            try { bf.delete(); } catch (Throwable ignored) {}
                            bed.remove(bName);
                            binChanged = true;
                        }
                    }
                }
                for (java.util.Map.Entry<String, ?> be : bsp.getAll().entrySet()) {
                    if (!(be.getValue() instanceof String)) continue;
                    try {
                        org.json.JSONObject jo = new org.json.JSONObject((String) be.getValue());
                        String joName = jo.optString("origName", "").trim().toLowerCase(java.util.Locale.US);
                        String joPath = jo.optString("origPath", "").trim();
                        if ((!joName.isEmpty() && targetNames.contains(joName))
                            || (!joPath.isEmpty() && !normOrig.isEmpty() && normalizeStoragePath(joPath).equals(normOrig))) {
                            bed.remove(be.getKey());
                            binChanged = true;
                        }
                    } catch (Throwable ignored) {}
                }
                if (binChanged) bed.commit();
            } catch (Throwable ignored) {}

            if (!targetNames.isEmpty()) {
                java.io.File[] roots = new java.io.File[]{
                    new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "MyTube"),
                    new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "MyTube"),
                    new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES), "MyTube"),
                    new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC), "MyTube")
                };
                for (java.io.File r : roots) purgeDirMatches(ctx, r, targetNames, 0);
                if (src != null && src.getParentFile() != null) {
                    java.io.File par = src.getParentFile();
                    String pp = par.getAbsolutePath().toLowerCase(java.util.Locale.US);
                    if (!pp.contains("/.locker") && !pp.contains("/vault_secure")) {
                        java.io.File[] pList = par.listFiles();
                        if (pList != null) {
                            for (java.io.File pf : pList) {
                                if (pf == null || !pf.isFile()) continue;
                                String pfn = pf.getName().trim().toLowerCase(java.util.Locale.US);
                                boolean hit = targetNames.contains(pfn);
                                if (!hit && pfn.startsWith(".trashed-")) {
                                    for (String tn : targetNames) {
                                        if (pfn.endsWith("-" + tn)) { hit = true; break; }
                                    }
                                }
                                if (hit) {
                                    try { deleteOriginalFileCompletely(ctx, pf, null); } catch (Throwable ignored) {}
                                    try { MediaDeleteHelper.cleanStaleMediaStoreEntry(ctx, pf); } catch (Throwable ignored) {}
                                }
                            }
                        }
                    }
                }
            }

            try { DownloadsLibraryActivity.clearLockedCaches(); } catch (Throwable ignored) {}
            try { DeviceMediaLibrariesActivity.clearLockedCaches(); } catch (Throwable ignored) {}
            try { DeviceAudioLibraryActivity.clearLockedCaches(); } catch (Throwable ignored) {}
            try { ProAudioPlayer.purgeLockedFile(src, origName); } catch (Throwable ignored) {}
            try { ProVideoPlayer.purgeLockedFile(ctx, src, origName); } catch (Throwable ignored) {}
            try { MediaDeleteHelper.bumpChangeVersion(); } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
    }

    public static boolean moveFileToLocker(Context ctx, File src, String origName, String origPath, String type, String mime) {
        if (ctx == null || src == null || !src.exists() || sMasterKey == null) return false;
        File dir = getLockerDir(ctx);
        String safeName = (origName != null && !origName.trim().isEmpty()) ? origName.trim() : src.getName();
        String[] cls = classifyExt(safeName);
        String finalType = (type != null && !type.isEmpty()) ? type : cls[0];
        String finalMime = (mime != null && !mime.isEmpty()) ? mime : cls[1];
        long origSize = src.length();

        String vaultName = "lk_" + System.currentTimeMillis() + ".vault";
        File dst = new File(dir, vaultName);
        boolean encOk = false;
        try (FileInputStream in = new FileInputStream(src)) {
            encOk = encryptStreamToVault(in, dst, sMasterKey);
        } catch (Throwable ignored) {}
        if (!encOk) return false;

        try {
            JSONObject meta = new JSONObject();
            meta.put("origName", safeName);
            meta.put("origPath", origPath != null ? origPath : src.getAbsolutePath());
            meta.put("origSize", origSize);
            meta.put("type", finalType);
            meta.put("mime", finalMime);
            meta.put("lockedAt", System.currentTimeMillis());
            ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE)
                .edit().putString("item_" + vaultName, meta.toString()).commit();
        } catch (Throwable ignored) {}

        deleteOriginalFileCompletely(ctx, src, null);
        purgeAllOutsideTraces(ctx, src, safeName, origPath != null ? origPath : src.getAbsolutePath(), origSize);
        MediaDeleteHelper.bumpChangeVersion();
        return true;
    }

    private String hashPin(String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(("mytube_salt_70_" + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format(Locale.US, "%02x", x));
            return sb.toString();
        } catch (Throwable t) {
            return pin;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try { getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
        rootContainer = new LinearLayout(this);
        rootContainer.setOrientation(LinearLayout.VERTICAL);
        rootContainer.setBackgroundColor(Color.parseColor("#0D1118"));
        setContentView(rootContainer);
        ThemeSyncManager.attachLiveThemeObserver(this, rootContainer);
        showPinScreen(false);
    }

    @Override
    protected void onDestroy() {
        isVaultUnlockedV92 = false;
        wipeMasterKey();
        cleanVaultTempFiles(this);
        try { pool.shutdownNow(); } catch (Throwable ignored) {}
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
        gd.setCornerRadius(dp(10));
        b.setBackground(gd);
        return b;
    }

    private void showPinScreen(boolean isChange) {
        changingPin = isChange;
        enteredPin = "";
        firstSetupPin = "";
        rootContainer.removeAllViews();
        rootContainer.setPadding(dp(20), dp(28), dp(20), dp(20));

        boolean hasPin = getSharedPreferences(PREF_LOCKER, MODE_PRIVATE).contains(KEY_PIN_HASH);

        pinTitleTv = new TextView(this);
        pinTitleTv.setText(isChange ? "Naya 4-Digit PIN Set Karein" : (hasPin ? "Private Locker Unlock" : "Naya 4-Digit PIN Banayein"));
        pinTitleTv.setTextColor(Color.WHITE);
        pinTitleTv.setTextSize(20);
        pinTitleTv.setGravity(Gravity.CENTER);
        rootContainer.addView(pinTitleTv);

        pinHintTv = new TextView(this);
        pinHintTv.setText(isChange || !hasPin ? "Apna 4-digit secret PIN chunein" : "Apna 4-digit PIN dalein");
        pinHintTv.setTextColor(Color.parseColor("#90A4AE"));
        pinHintTv.setTextSize(13);
        pinHintTv.setGravity(Gravity.CENTER);
        pinHintTv.setPadding(0, dp(6), 0, dp(18));
        rootContainer.addView(pinHintTv);

        pinDotsTv = new TextView(this);
        pinDotsTv.setText("○   ○   ○   ○");
        pinDotsTv.setTextColor(Color.parseColor("#64B5F6"));
        pinDotsTv.setTextSize(28);
        pinDotsTv.setGravity(Gravity.CENTER);
        pinDotsTv.setPadding(0, dp(8), 0, dp(22));
        rootContainer.addView(pinDotsTv);

        String[][] keys = {
            {"1", "2", "3"},
            {"4", "5", "6"},
            {"7", "8", "9"},
            {"Clear", "0", "⌫"}
        };

        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        for (String[] rowKeys : keys) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(58));
            rlp.setMargins(0, 0, 0, dp(10));
            for (int c = 0; c < 3; c++) {
                final String k = rowKeys[c];
                Button kb = makeBtn(k, k.length() == 1 ? "#1C2536" : "#2B3445");
                kb.setTextSize(k.length() == 1 ? 20 : 14);
                kb.setOnClickListener(v -> onPinKey(k));
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, dp(58), 1f);
                if (c > 0) klp.setMargins(dp(10), 0, 0, 0);
                row.addView(kb, klp);
            }
            pad.addView(row, rlp);
        }
        rootContainer.addView(pad, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button backBtn = makeBtn("Band Karo", "#37474F");
        backBtn.setOnClickListener(v -> {
            if (changingPin) showVaultScreen();
            else finish();
        });
        rootContainer.addView(backBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
    }

    private void updatePinDots() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append("   ");
            sb.append(i < enteredPin.length() ? "●" : "○");
        }
        pinDotsTv.setText(sb.toString());
    }

    private void onPinKey(String k) {
        if ("Clear".equals(k)) {
            enteredPin = "";
            updatePinDots();
            return;
        }
        if ("⌫".equals(k)) {
            if (enteredPin.length() > 0) {
                enteredPin = enteredPin.substring(0, enteredPin.length() - 1);
                updatePinDots();
            }
            return;
        }
        if (enteredPin.length() >= 4) return;
        enteredPin += k;
        updatePinDots();

        if (enteredPin.length() == 4) {
            SharedPreferences sp = getSharedPreferences(PREF_LOCKER, MODE_PRIVATE);
            String savedHash = sp.getString(KEY_PIN_HASH, null);

            if (changingPin || savedHash == null) {
                if (firstSetupPin.isEmpty()) {
                    firstSetupPin = enteredPin;
                    enteredPin = "";
                    updatePinDots();
                    pinTitleTv.setText("PIN Confirm Karein");
                    pinHintTv.setText("Wahi 4-digit PIN dubara dalein");
                } else {
                    if (firstSetupPin.equals(enteredPin)) {
                        sp.edit().putString(KEY_PIN_HASH, hashPin(enteredPin)).apply();
                        if (changingPin && sMasterKey != null) {
                            wrapAndSaveMasterKey(this, sMasterKey, enteredPin);
                        } else {
                            sMasterKey = unwrapOrCreateMasterKey(this, enteredPin);
                        }
                        Toast.makeText(this, "PIN save ho gaya!", Toast.LENGTH_SHORT).show();
                        showVaultScreen();
                    } else {
                        firstSetupPin = "";
                        enteredPin = "";
                        updatePinDots();
                        pinTitleTv.setText("PIN Match Nahi Hua!");
                        pinHintTv.setText("Dubara naya 4-digit PIN dalein");
                    }
                }
            } else {
                long nowMs = System.currentTimeMillis();
                long lockUntil = sp.getLong("pin_lock_until", 0L);
                if (nowMs < lockUntil) {
                    long secLeft = Math.max(1L, (lockUntil - nowMs + 999L) / 1000L);
                    enteredPin = "";
                    updatePinDots();
                    pinHintTv.setText("Locker locked! " + secLeft + " sec baad try karein.");
                    pinHintTv.setTextColor(Color.parseColor("#EF5350"));
                    return;
                }
                if (savedHash.equals(hashPin(enteredPin))) {
                    sp.edit().putInt("pin_fail_count", 0).putLong("pin_lock_until", 0L).apply();
                    sMasterKey = unwrapOrCreateMasterKey(this, enteredPin);
                    migrateLegacyLockerIfNeeded();
                    showVaultScreen();
                } else {
                    int fails = sp.getInt("pin_fail_count", 0) + 1;
                    enteredPin = "";
                    updatePinDots();
                    if (fails >= 5) {
                        sp.edit().putInt("pin_fail_count", 0).putLong("pin_lock_until", nowMs + 30000L).apply();
                        pinHintTv.setText("5 baar galat PIN! 30 second ke liye lock ho gaya.");
                    } else {
                        sp.edit().putInt("pin_fail_count", fails).apply();
                        pinHintTv.setText("Galat PIN! (" + (5 - fails) + " attempts bache hain)");
                    }
                    pinHintTv.setTextColor(Color.parseColor("#EF5350"));
                }
            }
        }
    }

    private void showVaultScreen() {
        isVaultUnlockedV92 = true;
        vaultSelectMode = false;
        selectedVaultNames.clear();
        rootContainer.removeAllViews();
        rootContainer.setPadding(dp(12), dp(16), dp(12), dp(12));

        vaultHeadBar = new LinearLayout(this);
        vaultHeadBar.setOrientation(LinearLayout.HORIZONTAL);
        vaultHeadBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Private Locker");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        vaultHeadBar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button selBtn = makeBtn("Select", "#1565C0");
        selBtn.setTextSize(11);
        selBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        selBtn.setOnClickListener(v -> {
            if (lockedItems.isEmpty()) { Toast.makeText(this, "Locker khali hai", Toast.LENGTH_SHORT).show(); return; }
            vaultSelectMode = true;
            selectedVaultNames.clear();
            scanAndRenderVault();
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        slp.setMargins(0, 0, dp(6), 0);
        vaultHeadBar.addView(selBtn, slp);

        Button pinBtn = makeBtn("Change PIN", "#263238");
        pinBtn.setTextSize(11);
        pinBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        pinBtn.setOnClickListener(v -> showPinScreen(true));
        vaultHeadBar.addView(pinBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
        rootContainer.addView(vaultHeadBar);

        vaultSelBar = new LinearLayout(this);
        vaultSelBar.setOrientation(LinearLayout.HORIZONTAL);
        vaultSelBar.setGravity(Gravity.CENTER_VERTICAL);
        vaultSelBar.setBackgroundColor(Color.parseColor("#2A1D12"));
        vaultSelBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        vaultSelBar.setVisibility(View.GONE);

        Button bCloseSel = makeBtn("✕", "#37474F");
        bCloseSel.setOnClickListener(v -> exitVaultSelectionMode());
        vaultSelBar.addView(bCloseSel, new LinearLayout.LayoutParams(dp(38), dp(36)));

        tvVaultSelCount = new TextView(this);
        tvVaultSelCount.setText("0 selected");
        tvVaultSelCount.setTextColor(Color.WHITE);
        tvVaultSelCount.setTextSize(16);
        tvVaultSelCount.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams vclp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        vclp.setMargins(dp(10), 0, dp(6), 0);
        vaultSelBar.addView(tvVaultSelCount, vclp);

        btnVaultSelAll = makeBtn("Select All", "#E65100");
        btnVaultSelAll.setTextSize(12);
        btnVaultSelAll.setPadding(dp(10), dp(4), dp(10), dp(4));
        btnVaultSelAll.setOnClickListener(v -> {
            if (selectedVaultNames.size() >= lockedItems.size() && !lockedItems.isEmpty()) selectedVaultNames.clear();
            else {
                selectedVaultNames.clear();
                for (LockedItem li : lockedItems) selectedVaultNames.add(li.file.getName());
            }
            scanAndRenderVault();
        });
        vaultSelBar.addView(btnVaultSelAll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        rootContainer.addView(vaultSelBar);

        infoTxt = new TextView(this);
        infoTxt.setTextColor(Color.parseColor("#9FB0C3"));
        infoTxt.setTextSize(12);
        infoTxt.setPadding(0, dp(4), 0, dp(8));
        rootContainer.addView(infoTxt);

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);

        Button addMtBtn = makeBtn("+ MyTube Se Lock", "#1565C0");
        addMtBtn.setTextSize(12);
        addMtBtn.setOnClickListener(v -> pickFromMyTubeToLock());
        addRow.addView(addMtBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));

        Button addGalBtn = makeBtn("+ Gallery Se Lock", "#6A1B9A");
        addGalBtn.setTextSize(12);
        addGalBtn.setOnClickListener(v -> pickFromGalleryToLock());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        glp.setMargins(dp(8), 0, 0, 0);
        addRow.addView(addGalBtn, glp);
        rootContainer.addView(addRow);

        ScrollView sv = new ScrollView(this);
        listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(0, dp(10), 0, dp(10));
        sv.addView(listLayout);
        rootContainer.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        vaultMultiBar = new LinearLayout(this);
        vaultMultiBar.setOrientation(LinearLayout.HORIZONTAL);
        vaultMultiBar.setVisibility(View.GONE);

        Button bUnhideAll = makeBtn("Unhide Selected", "#2E7D32");
        bUnhideAll.setOnClickListener(v -> unhideSelectedVaultItems());
        vaultMultiBar.addView(bUnhideAll, new LinearLayout.LayoutParams(0, dp(42), 1f));

        Button bDelAll = makeBtn("Delete Selected", "#C62828");
        bDelAll.setOnClickListener(v -> deleteSelectedVaultItems());
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        dlp.setMargins(dp(8), 0, 0, 0);
        vaultMultiBar.addView(bDelAll, dlp);
        rootContainer.addView(vaultMultiBar);

        vaultExitBtn = makeBtn("Lock & Band Karo", "#37474F");
        vaultExitBtn.setOnClickListener(v -> finish());
        rootContainer.addView(vaultExitBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        scanAndRenderVault();
    }

    @Override
    public void onBackPressed() {
        if (vaultSelectMode) {
            exitVaultSelectionMode();
            return;
        }
        super.onBackPressed();
    }

    private void exitVaultSelectionMode() {
        vaultSelectMode = false;
        selectedVaultNames.clear();
        scanAndRenderVault();
    }

    private void updateVaultSelUi() {
        if (vaultHeadBar != null) vaultHeadBar.setVisibility(vaultSelectMode ? View.GONE : View.VISIBLE);
        if (vaultSelBar != null) vaultSelBar.setVisibility(vaultSelectMode ? View.VISIBLE : View.GONE);
        if (vaultMultiBar != null) vaultMultiBar.setVisibility(vaultSelectMode ? View.VISIBLE : View.GONE);
        if (vaultExitBtn != null) vaultExitBtn.setVisibility(vaultSelectMode ? View.GONE : View.VISIBLE);
        if (tvVaultSelCount != null) tvVaultSelCount.setText(selectedVaultNames.size() + " selected");
        if (btnVaultSelAll != null) {
            btnVaultSelAll.setText(selectedVaultNames.size() >= lockedItems.size() && !lockedItems.isEmpty() ? "Clear All" : "Select All");
        }
    }

    private List<LockedItem> getSelectedVaultItems() {
        List<LockedItem> res = new ArrayList<>();
        for (LockedItem li : lockedItems) {
            if (selectedVaultNames.contains(li.file.getName())) res.add(li);
        }
        return res;
    }

    private void unhideSelectedVaultItems() {
        final List<LockedItem> sel = getSelectedVaultItems();
        if (sel.isEmpty() || sMasterKey == null) { Toast.makeText(this, "Pehle files select karein", Toast.LENGTH_SHORT).show(); return; }
        final byte[] keyCopy = java.util.Arrays.copyOf(sMasterKey, sMasterKey.length);
        Toast.makeText(this, sel.size() + " file(s) unhide ho rahi hain...", Toast.LENGTH_SHORT).show();
        pool.execute(() -> {
            int okCnt = 0;
            SharedPreferences.Editor ed = getSharedPreferences(PREF_LOCKER, MODE_PRIVATE).edit();
            for (LockedItem it : sel) {
                File dst = new File(it.origPath);
                File parent = dst.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                if (dst.exists()) {
                    String nm = dst.getName();
                    int dot = nm.lastIndexOf('.');
                    String stem = dot > 0 ? nm.substring(0, dot) : nm;
                    String ext = dot > 0 ? nm.substring(dot) : "";
                    int n = 1;
                    while (dst.exists()) { dst = new File(parent, stem + "_unlocked" + n + ext); n++; }
                }
                if (decryptVaultToFile(it.file, dst, keyCopy)) {
                    try { it.file.delete(); } catch (Throwable ignored) {}
                    ed.remove("item_" + it.file.getName());
                    MediaScannerConnection.scanFile(this, new String[]{dst.getAbsolutePath()}, null, null);
                    okCnt++;
                }
            }
            ed.apply();
            java.util.Arrays.fill(keyCopy, (byte) 0);
            final int finalOk = okCnt;
            mainHandler.post(() -> {
                if (isFinishing()) return;
                vaultSelectMode = false;
                selectedVaultNames.clear();
                Toast.makeText(this, finalOk + " file(s) unhide ho gayi!", Toast.LENGTH_SHORT).show();
                scanAndRenderVault();
            });
        });
    }

    private void deleteSelectedVaultItems() {
        final List<LockedItem> sel = getSelectedVaultItems();
        if (sel.isEmpty()) { Toast.makeText(this, "Pehle files select karein", Toast.LENGTH_SHORT).show(); return; }
        new AlertDialog.Builder(this)
            .setTitle("Delete " + sel.size() + " locked file(s)?")
            .setMessage("Yeh selected files Private Locker se hamesha ke liye delete ho jayengi.")
            .setPositiveButton("Delete Forever", (d, w) -> {
                int del = 0;
                SharedPreferences.Editor ed = getSharedPreferences(PREF_LOCKER, MODE_PRIVATE).edit();
                for (LockedItem it : sel) {
                    if (it.file.delete() || !it.file.exists()) {
                        ed.remove("item_" + it.file.getName());
                        del++;
                    }
                }
                ed.apply();
                vaultSelectMode = false;
                selectedVaultNames.clear();
                Toast.makeText(this, del + " file(s) delete ho gayi!", Toast.LENGTH_SHORT).show();
                scanAndRenderVault();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void pickFromMyTubeToLock() {
        if (!isVaultUnlockedV92) { Toast.makeText(this, "Pehle Private Locker PIN daal kar unlock karein!", Toast.LENGTH_SHORT).show(); return; }

        File base = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube");
        final List<File> found = new ArrayList<>();
        collectNormalFiles(base, found);
        Collections.sort(found, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        if (found.isEmpty()) {
            Toast.makeText(this, "MyTube folder mein koi file nahi mili", Toast.LENGTH_SHORT).show();
            return;
        }
        showThumbPickerV92(found);
    }

    private static android.graphics.Bitmap makeBadgeBmpV92(String label, int color) {
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        cv.drawRoundRect(new android.graphics.RectF(0, 0, 96, 96), 16, 16, p);
        p.setColor(android.graphics.Color.WHITE);
        p.setTextSize(26);
        p.setFakeBoldText(true);
        p.setTextAlign(android.graphics.Paint.Align.CENTER);
        cv.drawText(label, 48, 57, p);
        return b;
    }

    private static String fmtSzV92(long n) {
        if (n >= 1048576L) return String.format(java.util.Locale.US, "%.1f MB", n / 1048576.0);
        return Math.max(1L, Math.round(n / 1024.0)) + " KB";
    }

    private void showThumbPickerV92(final java.util.List<File> found) {
        final int limit = Math.min(found.size(), 150);
        final java.util.List<File> list = found.subList(0, limit);
        final java.util.LinkedHashSet<String> picked = new java.util.LinkedHashSet<>();
        final android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF0F172A);
        box.setPadding(dp(12), dp(14), dp(12), dp(10));

        LinearLayout hdrRow = new LinearLayout(this);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
        hdrRow.setPadding(dp(4), 0, dp(4), dp(10));

        android.widget.TextView hdr = new android.widget.TextView(this);
        hdr.setText("Lock Files (" + limit + ")");
        hdr.setTextColor(android.graphics.Color.WHITE);
        hdr.setTextSize(16);
        hdr.setTypeface(null, android.graphics.Typeface.BOLD);
        hdrRow.addView(hdr, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Button bSelAll = makeBtn("Select All", "#E65100");
        bSelAll.setTextSize(11.5f);
        bSelAll.setPadding(dp(10), dp(4), dp(10), dp(4));
        hdrRow.addView(bSelAll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
        box.addView(hdrRow);

        final android.util.LruCache<String, android.graphics.Bitmap> cache = new android.util.LruCache<>(48);
        final java.util.concurrent.ExecutorService pPool = java.util.concurrent.Executors.newFixedThreadPool(2);
        final android.os.Handler uiH = new android.os.Handler(android.os.Looper.getMainLooper());
        final android.graphics.Bitmap bmpAud = makeBadgeBmpV92("MP3", 0xFF15803D);
        final android.graphics.Bitmap bmpPdf = makeBadgeBmpV92("PDF", 0xFFB91C1C);
        final android.graphics.Bitmap bmpFile = makeBadgeBmpV92("FILE", 0xFF1D4ED8);
        final android.graphics.Bitmap bmpLoad = makeBadgeBmpV92("...", 0xFF334155);

        android.widget.ListView lv = new android.widget.ListView(this);
        lv.setDividerHeight(dp(6));
        lv.setDivider(new android.graphics.drawable.ColorDrawable(0xFF0F172A));

        final Button btnLockSel = makeBtn("Lock Selected (0)", "#2563EB");
        final android.widget.BaseAdapter[] adRef = {null};
        final Runnable refreshPickerUi = () -> {
            btnLockSel.setText("Lock Selected (" + picked.size() + ")");
            bSelAll.setText(picked.size() >= list.size() && !list.isEmpty() ? "Clear All" : "Select All");
            if (adRef[0] != null) adRef[0].notifyDataSetChanged();
        };

        android.widget.BaseAdapter ad = new android.widget.BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public Object getItem(int i) { return list.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public android.view.View getView(int i, android.view.View cv, android.view.ViewGroup parent) {
                final File f = list.get(i);
                final String pth = f.getAbsolutePath();
                final boolean isSel = picked.contains(pth);
                android.widget.LinearLayout row = new android.widget.LinearLayout(PrivateLockerActivity.this);
                row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(8), dp(10), dp(8));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(isSel ? 0xFF2E2216 : 0xFF1E293B);
                bg.setCornerRadius(dp(10));
                if (isSel) bg.setStroke(dp(2), 0xFFFF8800);
                row.setBackground(bg);

                TextView chk = new TextView(PrivateLockerActivity.this);
                chk.setText(isSel ? "✓" : "");
                chk.setTextColor(Color.WHITE);
                chk.setTextSize(13);
                chk.setTypeface(null, android.graphics.Typeface.BOLD);
                chk.setGravity(Gravity.CENTER);
                GradientDrawable cbg = new GradientDrawable();
                cbg.setShape(GradientDrawable.OVAL);
                cbg.setColor(isSel ? 0xFFFF8800 : Color.TRANSPARENT);
                cbg.setStroke(dp(2), isSel ? 0xFFFF8800 : 0xFF94A3B8);
                chk.setBackground(cbg);
                LinearLayout.LayoutParams cklp = new LinearLayout.LayoutParams(dp(24), dp(24));
                cklp.rightMargin = dp(8);
                row.addView(chk, cklp);

                final android.widget.ImageView iv = new android.widget.ImageView(PrivateLockerActivity.this);
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setTag(pth);
                row.addView(iv, new android.widget.LinearLayout.LayoutParams(dp(52), dp(52)));

                String low = f.getName().toLowerCase(java.util.Locale.US);
                final boolean isVid = low.endsWith(".mp4") || low.endsWith(".mkv") || low.endsWith(".webm") || low.endsWith(".mov") || low.endsWith(".3gp");
                final boolean isImg = low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp") || low.endsWith(".gif");
                final boolean isAud = low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".aac") || low.endsWith(".opus") || low.endsWith(".wav");
                final boolean isPdf = low.endsWith(".pdf");
                String typeTag = isVid ? "Video" : (isImg ? "Photo" : (isAud ? "Audio" : (isPdf ? "PDF" : "File")));

                android.graphics.Bitmap cached = cache.get(pth);
                if (cached != null) iv.setImageBitmap(cached);
                else if (isAud) iv.setImageBitmap(bmpAud);
                else if (isPdf) iv.setImageBitmap(bmpPdf);
                else if (!isImg && !isVid) iv.setImageBitmap(bmpFile);
                else {
                    iv.setImageBitmap(bmpLoad);
                    pPool.submit(() -> {
                        android.graphics.Bitmap b = null;
                        try {
                            if (isImg) {
                                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                                o.inJustDecodeBounds = true;
                                android.graphics.BitmapFactory.decodeFile(pth, o);
                                int s = 1;
                                while (o.outWidth / s > 180 && o.outHeight / s > 180) s *= 2;
                                android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
                                o2.inSampleSize = s;
                                b = android.graphics.BitmapFactory.decodeFile(pth, o2);
                            } else if (isVid) {
                                b = android.media.ThumbnailUtils.createVideoThumbnail(pth, android.provider.MediaStore.Images.Thumbnails.MINI_KIND);
                            }
                        } catch (Throwable ignored) {}
                        final android.graphics.Bitmap fb = (b != null) ? b : makeBadgeBmpV92(isVid ? "VID" : "IMG", 0xFF0284C7);
                        cache.put(pth, fb);
                        uiH.post(() -> { if (pth.equals(iv.getTag())) iv.setImageBitmap(fb); });
                    });
                }

                android.widget.LinearLayout info = new android.widget.LinearLayout(PrivateLockerActivity.this);
                info.setOrientation(android.widget.LinearLayout.VERTICAL);
                android.widget.LinearLayout.LayoutParams ilp = new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                ilp.leftMargin = dp(10);
                ilp.rightMargin = dp(6);

                android.widget.TextView tvN = new android.widget.TextView(PrivateLockerActivity.this);
                tvN.setText(f.getName());
                tvN.setTextColor(android.graphics.Color.WHITE);
                tvN.setTextSize(13);
                tvN.setMaxLines(2);
                tvN.setEllipsize(android.text.TextUtils.TruncateAt.END);
                info.addView(tvN);

                android.widget.TextView tvM = new android.widget.TextView(PrivateLockerActivity.this);
                tvM.setText(typeTag + " • " + fmtSzV92(f.length()));
                tvM.setTextColor(0xFF94A3B8);
                tvM.setTextSize(11);
                info.addView(tvM);
                row.addView(info, ilp);

                row.setClickable(true);
                row.setOnClickListener(v -> {
                    if (picked.contains(pth)) picked.remove(pth);
                    else picked.add(pth);
                    refreshPickerUi.run();
                });
                return row;
            }
        };
        adRef[0] = ad;
        lv.setAdapter(ad);

        bSelAll.setOnClickListener(v -> {
            if (picked.size() >= list.size()) picked.clear();
            else {
                picked.clear();
                for (File f : list) picked.add(f.getAbsolutePath());
            }
            refreshPickerUi.run();
        });

        box.addView(lv, new android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        LinearLayout botRow = new LinearLayout(this);
        botRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brlp.topMargin = dp(8);

        android.widget.Button btnClose = makeBtn("Band Karo", "#37474F");
        btnClose.setOnClickListener(v -> dlg.dismiss());
        botRow.addView(btnClose, new LinearLayout.LayoutParams(0, dp(42), 1f));

        btnLockSel.setOnClickListener(v -> {
            if (picked.isEmpty()) { Toast.makeText(PrivateLockerActivity.this, "Pehle files tick karein", Toast.LENGTH_SHORT).show(); return; }
            int moved = 0;
            for (File f : list) {
                if (!picked.contains(f.getAbsolutePath())) continue;
                String[] cls = classifyExt(f.getName());
                if (moveFileToLocker(PrivateLockerActivity.this, f, f.getName(), f.getAbsolutePath(), cls[0], cls[1])) {
                    moved++;
                }
            }
            Toast.makeText(PrivateLockerActivity.this, moved + " file(s) Private Locker mein lock ho gayi!", Toast.LENGTH_SHORT).show();
            scanAndRenderVault();
            dlg.dismiss();
        });
        LinearLayout.LayoutParams lslp = new LinearLayout.LayoutParams(0, dp(42), 1.4f);
        lslp.leftMargin = dp(8);
        botRow.addView(btnLockSel, lslp);
        box.addView(botRow, brlp);

        dlg.setOnDismissListener(d -> {
            try { pPool.shutdownNow(); } catch (Throwable ignored) {}
        });
        dlg.setContentView(box);
        if (dlg.getWindow() != null) {
            int sw = getResources().getDisplayMetrics().widthPixels;
            int sh = getResources().getDisplayMetrics().heightPixels;
            dlg.getWindow().setLayout((int) (sw * 0.94), (int) (sh * 0.84));
        }
        dlg.show();
    }

    private void collectNormalFiles(File dir, List<File> out) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (f == null || f.getName().startsWith(".")) continue;
            if (f.isDirectory()) collectNormalFiles(f, out);
            else if (f.isFile() && f.length() > 0) out.add(f);
        }
    }

    private void pickFromGalleryToLock() {
        if (!isVaultUnlockedV92) { Toast.makeText(this, "Pehle Private Locker PIN daal kar unlock karein!", Toast.LENGTH_SHORT).show(); return; }
        String[] opts = new String[]{
            "Gallery (Photos & Videos)",
            "Audio / Music Apps",
            "File Manager (Home Page)"
        };
        new AlertDialog.Builder(this)
            .setTitle("Lock Karne Ke Liye Kahan Se Chunein?")
            .setItems(opts, (d, which) -> {
                if (which == 0) {
                    try {
                        Intent i = new Intent(Intent.ACTION_PICK);
                        i.setType("*/*");
                        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
                        startActivityForResult(Intent.createChooser(i, "Gallery Chunein"), REQ_PICK_FILE);
                    } catch (Throwable t) {
                        Intent fb = new Intent(Intent.ACTION_GET_CONTENT);
                        fb.addCategory(Intent.CATEGORY_OPENABLE);
                        fb.setType("image/*");
                        startActivityForResult(Intent.createChooser(fb, "Gallery Chunein"), REQ_PICK_FILE);
                    }
                } else if (which == 1) {
                    try {
                        Intent i = new Intent(Intent.ACTION_PICK, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
                        if (i.resolveActivity(getPackageManager()) != null) {
                            startActivityForResult(Intent.createChooser(i, "Audio App Chunein"), REQ_PICK_FILE);
                            return;
                        }
                    } catch (Throwable ignored) {}
                    Intent fb = new Intent(Intent.ACTION_GET_CONTENT);
                    fb.addCategory(Intent.CATEGORY_OPENABLE);
                    fb.setType("audio/*");
                    startActivityForResult(Intent.createChooser(fb, "Audio App Chunein"), REQ_PICK_FILE);
                } else {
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
                            fm.setType("*/*");
                            fm.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "image/*", "audio/*", "application/pdf"});
                            fm.setPackage(pkg);
                            if (fm.resolveActivity(pm) != null) {
                                startActivityForResult(fm, REQ_PICK_FILE);
                                return;
                            }
                        } catch (Throwable ignored) {}
                    }
                    try {
                        Intent doc = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        doc.addCategory(Intent.CATEGORY_OPENABLE);
                        doc.setType("*/*");
                        doc.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "image/*", "audio/*", "application/pdf"});
                        if (Build.VERSION.SDK_INT >= 26) {
                            doc.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse("content://com.android.externalstorage.documents/document/primary%3A"));
                        }
                        startActivityForResult(doc, REQ_PICK_FILE);
                    } catch (Throwable t) {
                        Toast.makeText(this, "File Manager open nahi ho paya", Toast.LENGTH_SHORT).show();
                    }
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DELETE_ORIG) return;
        if (!isVaultUnlockedV92) { Toast.makeText(this, "Pehle Private Locker PIN daal kar unlock karein!", Toast.LENGTH_SHORT).show(); return; }
        if (requestCode == REQ_PICK_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            String dispName = "locked_" + System.currentTimeMillis();
            String resolvedPath = null;
            long origSz = -1L;
            try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    if (c.getString(0) != null) dispName = c.getString(0);
                    if (c.getColumnCount() > 1) origSz = c.getLong(1);
                }
            } catch (Throwable ignored) {}
            try (Cursor c2 = getContentResolver().query(uri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
                if (c2 != null && c2.moveToFirst()) {
                    String dpth = c2.getString(0);
                    if (dpth != null && !dpth.isEmpty()) resolvedPath = dpth;
                }
            } catch (Throwable ignored) {}
            if (resolvedPath == null || resolvedPath.isEmpty()) {
                try {
                    if ("com.android.externalstorage.documents".equals(uri.getAuthority())) {
                        String docId = DocumentsContract.getDocumentId(uri);
                        if (docId != null && docId.startsWith("primary:")) {
                            resolvedPath = new File(Environment.getExternalStorageDirectory(), docId.substring(8)).getAbsolutePath();
                        }
                    }
                } catch (Throwable ignored) {}
            }
            final String fName = dispName;
            final String fRealPath = resolvedPath;
            final long fOrigSz = origSz;
            final String[] cls = classifyExt(fName);
            Toast.makeText(this, "Locker mein import ho raha hai...", Toast.LENGTH_SHORT).show();
            pool.execute(() -> {
                File dir = getLockerDir(this);
                String vaultName = "lk_" + System.currentTimeMillis() + ".vault";
                File dst = new File(dir, vaultName);
                boolean ok = false;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in != null && sMasterKey != null) {
                        ok = encryptStreamToVault(in, dst, sMasterKey);
                    }
                } catch (Throwable ignored) {}
                if (ok) {
                    String sub = "video".equals(cls[0]) ? "Video" : ("audio".equals(cls[0]) ? "MP3" : ("pdf".equals(cls[0]) ? "PDF" : "Photos"));
                    File origRestore = (fRealPath != null && !fRealPath.isEmpty())
                        ? new File(fRealPath)
                        : new File(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube/" + sub), fName);
                    try {
                        JSONObject meta = new JSONObject();
                        meta.put("origName", fName);
                        meta.put("origPath", origRestore.getAbsolutePath());
                        if (fOrigSz > 0) meta.put("origSize", fOrigSz);
                        meta.put("type", cls[0]);
                        meta.put("mime", cls[1]);
                        meta.put("lockedAt", System.currentTimeMillis());
                        getSharedPreferences(PREF_LOCKER, MODE_PRIVATE)
                            .edit().putString("item_" + vaultName, meta.toString()).apply();
                    } catch (Throwable ignored) {}
                    deleteOriginalFileCompletely(this, origRestore.exists() ? origRestore : null, uri);
                    purgeAllOutsideTraces(this, origRestore, fName, origRestore.getAbsolutePath(), fOrigSz > 0 ? fOrigSz : dst.length());
                    MediaDeleteHelper.bumpChangeVersion();
                    mainHandler.post(() -> {
                        if (isFinishing()) return;
                        Toast.makeText(this, "Private Locker mein lock ho gaya!", Toast.LENGTH_SHORT).show();
                        scanAndRenderVault();
                    });
                } else {
                    try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
                    mainHandler.post(() -> Toast.makeText(this, "File import fail ho gayi", Toast.LENGTH_SHORT).show());
                }
            });
        }
    }

    private void migrateLegacyLockerIfNeeded() {
        if (sMasterKey == null) return;
        final byte[] keyCopy = java.util.Arrays.copyOf(sMasterKey, sMasterKey.length);
        pool.execute(() -> {
            try {
                File legacyDir = getLegacyLockerDir();
                if (!legacyDir.exists() || !legacyDir.isDirectory()) return;
                File[] oldFiles = legacyDir.listFiles();
                if (oldFiles == null || oldFiles.length == 0) return;
                File newDir = getLockerDir(this);
                int moved = 0;
                for (File lf : oldFiles) {
                    if (lf == null || !lf.isFile() || lf.getName().startsWith(".")) continue;
                    File dst = new File(newDir, lf.getName());
                    boolean ok = false;
                    try (FileInputStream in = new FileInputStream(lf)) {
                        ok = encryptStreamToVault(in, dst, keyCopy);
                    } catch (Throwable ignored) {}
                    if (ok) {
                        try { lf.delete(); } catch (Throwable ignored) {}
                        moved++;
                    }
                }
                if (moved > 0) {
                    try {
                        File nom = new File(legacyDir, ".nomedia");
                        if (nom.exists()) nom.delete();
                        legacyDir.delete();
                    } catch (Throwable ignored) {}
                    final int finalMoved = moved;
                    mainHandler.post(() -> {
                        if (!isFinishing()) {
                            Toast.makeText(this, "Purani " + finalMoved + " files AES-256 hidden vault mein shift ho gayin!", Toast.LENGTH_SHORT).show();
                            scanAndRenderVault();
                        }
                    });
                }
            } finally {
                java.util.Arrays.fill(keyCopy, (byte) 0);
            }
        });
    }

    private void scanAndRenderVault() {
        lockedItems.clear();
        File dir = getLockerDir(this);
        File[] list = dir.listFiles();
        SharedPreferences sp = getSharedPreferences(PREF_LOCKER, MODE_PRIVATE);
        if (list != null) {
            for (File f : list) {
                if (f == null || !f.isFile() || f.getName().startsWith(".")) continue;
                String raw = sp.getString("item_" + f.getName(), null);
                String name = f.getName();
                String origPath = new File(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube"), name).getAbsolutePath();
                String type = "video";
                String mime = "video/mp4";
                long ts = f.lastModified();
                if (raw != null) {
                    try {
                        JSONObject o = new JSONObject(raw);
                        name = o.optString("origName", name);
                        origPath = o.optString("origPath", origPath);
                        type = o.optString("type", type);
                        mime = o.optString("mime", mime);
                        ts = o.optLong("lockedAt", ts);
                    } catch (Throwable ignored) {}
                }
                lockedItems.add(new LockedItem(f, name, origPath, type, mime, ts));
            }
        }
        Collections.sort(lockedItems, (a, b) -> Long.compare(b.lockedAt, a.lockedAt));

        listLayout.removeAllViews();
        if (lockedItems.isEmpty()) {
            infoTxt.setText("Private Locker khali hai — yahan rakhi files Gallery mein nahi dikhengi.");
            return;
        }
        infoTxt.setText(lockedItems.size() + " hidden files locked hain (Gallery se safe)");

        updateVaultSelUi();
        for (final LockedItem it : lockedItems) {
            final boolean isSel = vaultSelectMode && selectedVaultNames.contains(it.file.getName());
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor(isSel ? "#2E2216" : "#1A2233"));
            bg.setCornerRadius(dp(10));
            if (isSel) bg.setStroke(dp(2), Color.parseColor("#FF8800"));
            card.setBackground(bg);
            card.setPadding(dp(10), dp(10), dp(10), dp(10));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.setMargins(0, 0, 0, dp(8));
            card.setLayoutParams(cp);

            if (vaultSelectMode) {
                TextView chk = new TextView(this);
                chk.setText(isSel ? "✓" : "");
                chk.setTextColor(Color.WHITE);
                chk.setTextSize(13);
                chk.setTypeface(null, android.graphics.Typeface.BOLD);
                chk.setGravity(Gravity.CENTER);
                GradientDrawable cbg = new GradientDrawable();
                cbg.setShape(GradientDrawable.OVAL);
                cbg.setColor(isSel ? Color.parseColor("#FF8800") : Color.TRANSPARENT);
                cbg.setStroke(dp(2), isSel ? Color.parseColor("#FF8800") : Color.parseColor("#78909C"));
                chk.setBackground(cbg);
                LinearLayout.LayoutParams cklp = new LinearLayout.LayoutParams(dp(24), dp(24));
                cklp.setMargins(0, 0, dp(8), 0);
                card.addView(chk, cklp);
            }
            TextView badge = new TextView(this);
            badge.setText("video".equals(it.type) ? "▶" : ("audio".equals(it.type) ? "♪" : ("photo".equals(it.type) ? "IMG" : "FILE")));
            badge.setTextColor(Color.WHITE);
            badge.setTextSize(14);
            badge.setGravity(Gravity.CENTER);
            GradientDrawable bbg = new GradientDrawable();
            bbg.setColor(Color.parseColor("#2E3B55"));
            bbg.setCornerRadius(dp(8));
            badge.setBackground(bbg);
            card.addView(badge, new LinearLayout.LayoutParams(dp(46), dp(46)));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(10), 0, dp(8), 0);

            TextView nm = new TextView(this);
            nm.setText(it.origName);
            nm.setTextColor(Color.WHITE);
            nm.setTextSize(13);
            nm.setMaxLines(2);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(nm);

            String dt = new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date(it.lockedAt));
            TextView meta = new TextView(this);
            meta.setText(String.format(Locale.US, "%.1f MB • %s", it.size / 1048576.0, dt));
            meta.setTextColor(Color.parseColor("#90A4AE"));
            meta.setTextSize(11);
            col.addView(meta);
            card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            card.setClickable(true);
            card.setLongClickable(true);
            if (vaultSelectMode) {
                card.setOnClickListener(v -> {
                    String k = it.file.getName();
                    if (selectedVaultNames.contains(k)) selectedVaultNames.remove(k);
                    else selectedVaultNames.add(k);
                    scanAndRenderVault();
                });
            } else {
                Button unhideBtn = makeBtn("Unhide", "#2E7D32");
                unhideBtn.setTextSize(11);
                unhideBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
                unhideBtn.setOnClickListener(v -> unhideItem(it));
                card.addView(unhideBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
                card.setOnClickListener(v -> showLockedActions(it));
                card.setOnLongClickListener(v -> {
                    vaultSelectMode = true;
                    selectedVaultNames.add(it.file.getName());
                    scanAndRenderVault();
                    return true;
                });
            }
            listLayout.addView(card);
        }
    }

    private void showLockedActions(final LockedItem it) {
        String[] opts = new String[]{"View / Play Inside Locker", "Unhide (Gallery Mein Wapis)", "Delete Forever"};
        new AlertDialog.Builder(this)
            .setTitle(it.origName)
            .setItems(opts, (d, which) -> {
                if (which == 0) viewLockedItem(it);
                else if (which == 1) unhideItem(it);
                else confirmDeleteLocked(it);
            })
            .show();
    }

    private void viewLockedItem(final LockedItem it) {
        if (sMasterKey == null) {
            Toast.makeText(this, "Pehle PIN dal kar unlock karein", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!"video".equals(it.type) && !"photo".equals(it.type) && !"audio".equals(it.type)) {
            Toast.makeText(this, "Is file ko dekhne ke liye Unhide karein", Toast.LENGTH_SHORT).show();
            return;
        }
        final byte[] keyCopy = java.util.Arrays.copyOf(sMasterKey, sMasterKey.length);
        Toast.makeText(this, "Unlock ho raha hai...", Toast.LENGTH_SHORT).show();
        pool.execute(() -> {
            String ext = ".tmp";
            int dot = it.origName != null ? it.origName.lastIndexOf('.') : -1;
            if (dot > 0 && dot < it.origName.length() - 1) ext = it.origName.substring(dot);
            final File tmp = new File(getCacheDir(), "vplay_" + System.currentTimeMillis() + ext);
            boolean ok = decryptVaultToFile(it.file, tmp, keyCopy);
            java.util.Arrays.fill(keyCopy, (byte) 0);
            if (!ok) {
                mainHandler.post(() -> {
                    if (!isFinishing()) Toast.makeText(this, "File decrypt nahi ho payi", Toast.LENGTH_SHORT).show();
                });
                return;
            }
            if ("photo".equals(it.type)) {
                Bitmap b = null;
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(tmp.getAbsolutePath(), o);
                    int s = 1;
                    while ((o.outWidth / s) > 1600 || (o.outHeight / s) > 1600) s *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = s;
                    b = BitmapFactory.decodeFile(tmp.getAbsolutePath(), o2);
                } catch (Throwable ignored) {}
                try { tmp.delete(); } catch (Throwable ignored) {}
                final Bitmap finalBmp = b;
                mainHandler.post(() -> {
                    if (isFinishing()) return;
                    final Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
                    LinearLayout root = new LinearLayout(this);
                    root.setOrientation(LinearLayout.VERTICAL);
                    root.setBackgroundColor(Color.BLACK);
                    root.setPadding(dp(10), dp(14), dp(10), dp(12));
                    ImageView iv = new ImageView(this);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    if (finalBmp != null) iv.setImageBitmap(finalBmp);
                    root.addView(iv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
                    Button cl = makeBtn("Band Karo", "#37474F");
                    cl.setOnClickListener(v -> dlg.dismiss());
                    root.addView(cl, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));
                    dlg.setContentView(root);
                    dlg.show();
                });
            } else {
                mainHandler.post(() -> {
                    if (isFinishing()) { try { tmp.delete(); } catch (Throwable ignored) {} return; }
                    if ("video".equals(it.type)) ProVideoPlayer.show(this, tmp, it.origName, null);
                    else ProAudioPlayer.show(this, tmp, it.origName, null);
                });
            }
        });
    }

    private void unhideItem(final LockedItem it) {
        if (sMasterKey == null) return;
        final byte[] keyCopy = java.util.Arrays.copyOf(sMasterKey, sMasterKey.length);
        Toast.makeText(this, "Unhide ho raha hai...", Toast.LENGTH_SHORT).show();
        pool.execute(() -> {
            File dst = new File(it.origPath);
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (dst.exists()) {
                String nm = dst.getName();
                int dot = nm.lastIndexOf('.');
                String stem = dot > 0 ? nm.substring(0, dot) : nm;
                String ext = dot > 0 ? nm.substring(dot) : "";
                int n = 1;
                while (dst.exists()) {
                    dst = new File(parent, stem + "_unlocked" + n + ext);
                    n++;
                }
            }
            boolean ok = decryptVaultToFile(it.file, dst, keyCopy);
            java.util.Arrays.fill(keyCopy, (byte) 0);
            final File finalDst = dst;
            if (ok) {
                try { it.file.delete(); } catch (Throwable ignored) {}
                getSharedPreferences(PREF_LOCKER, MODE_PRIVATE).edit().remove("item_" + it.file.getName()).apply();
                MediaScannerConnection.scanFile(this, new String[]{finalDst.getAbsolutePath()}, null, null);
                mainHandler.post(() -> {
                    if (isFinishing()) return;
                    Toast.makeText(this, "Unhidden: " + finalDst.getName(), Toast.LENGTH_SHORT).show();
                    scanAndRenderVault();
                });
            } else {
                mainHandler.post(() -> {
                    if (!isFinishing()) Toast.makeText(this, "Unhide nahi ho paya", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void confirmDeleteLocked(final LockedItem it) {
        new AlertDialog.Builder(this)
            .setTitle("Delete Forever?")
            .setMessage(it.origName + "\n\nYeh file hamesha ke liye delete ho jayegi.")
            .setPositiveButton("Delete", (d, w) -> {
                if (it.file.delete()) {
                    getSharedPreferences(PREF_LOCKER, MODE_PRIVATE).edit().remove("item_" + it.file.getName()).apply();
                    Toast.makeText(this, "Deleted!", Toast.LENGTH_SHORT).show();
                    scanAndRenderVault();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    public static String hashPinStatic(String pin) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(("mytube_salt_70_" + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format(java.util.Locale.US, "%02x", x));
            return sb.toString();
        } catch (Throwable t) {
            return pin;
        }
    }

    public static void verifyPinAndRun(final android.content.Context ctx, final String title, final Runnable onOk) {
        if (ctx == null || onOk == null) return;
        final android.content.SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, android.content.Context.MODE_PRIVATE);
        final String savedHash = sp.getString(KEY_PIN_HASH, "");
        if (savedHash == null || savedHash.isEmpty()) {
            new android.app.AlertDialog.Builder(ctx)
                .setTitle("PIN Set Nahi Hai")
                .setMessage("Bina PIN dale Private Locker mein file add nahi kar sakte. Pehle Private Locker khol kar apna PIN set karein.")
                .setPositiveButton("OK", null)
                .show();
            return;
        }
        final android.widget.EditText et = new android.widget.EditText(ctx);
        et.setHint("Apna Private Locker PIN dalein");
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        android.widget.LinearLayout wrap = new android.widget.LinearLayout(ctx);
        int p = Math.round(18 * ctx.getResources().getDisplayMetrics().density);
        wrap.setPadding(p, p / 2, p, 0);
        wrap.addView(et, new android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        new android.app.AlertDialog.Builder(ctx)
            .setTitle(title != null ? title : "Private Locker PIN Dalein")
            .setView(wrap)
            .setPositiveButton("Confirm", (d, w) -> {
                String pin = et.getText() != null ? et.getText().toString().trim() : "";
                if (!pin.isEmpty() && hashPinStatic(pin).equals(savedHash)) {
                    boolean alreadyOpen = (sMasterKey != null);
                    if (!alreadyOpen) sMasterKey = unwrapOrCreateMasterKey(ctx, pin);
                    try {
                        onOk.run();
                    } finally {
                        if (!alreadyOpen) wipeMasterKey();
                    }
                } else {
                    android.widget.Toast.makeText(ctx, "Galat PIN! File locker mein move nahi hui.", android.widget.Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

}
