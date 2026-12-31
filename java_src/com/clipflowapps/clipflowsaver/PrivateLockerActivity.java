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

    private static final String KEY_PIN_SALT_V3 = "pin_salt_v3", KEY_PIN_HASH_V3 = "pin_pbkdf2_v3";
    private static final String KEY_WRAPPED_MK = "wrapped_mk_v2", KEY_WRAPPED_MK_V3 = "wrapped_mk_v3";
    private static final String KEY_FAIL_CNT = "pin_fail_count", KEY_LOCK_UNTIL = "pin_lock_until";
    private static final String KEY_BIO_ENABLED_V310 = "locker_bio_enabled_v310", KEY_BIO_MK_V310 = "locker_bio_mk_v310";
    private android.os.CancellationSignal activeLockerBioSig = null;
    private static final int PBKDF2_ITERS = 20000, REQ_EXPORT_BACKUP = 8823, REQ_IMPORT_BACKUP = 8824;
    private static final byte[] VAULT_MAGIC = {'M', 'T', 'V', '2'}, VAULT_MAGIC_V3 = {'M', 'T', 'V', '3'}, BACKUP_MAGIC = {'M', 'T', 'B', 'K'};
    private static volatile byte[] sMasterKey = null;
    private android.widget.ListView vaultListView;
    private android.widget.BaseAdapter vaultAdapter;
    private String pendingExportPwd = null;

    public static File getLockerDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "vault_secure");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static File getLegacyLockerDir() {
        return new File(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube"), ".locker");
    }

    private static String bytesToHexL(byte[] d) {
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    private static byte[] hexToBytes(String h) {
        if (h == null || (h.length() % 2) != 0) return new byte[0];
        byte[] o = new byte[h.length() / 2];
        for (int i = 0; i < o.length; i++) o[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        return o;
    }

    private static byte[] pbkdf2HmacSha256(String pw, byte[] salt, int iters, int dkLen) throws Exception {
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(pw.getBytes("UTF-8"), "HmacSHA256"));
        int blocks = (dkLen + 31) / 32;
        byte[] dk = new byte[dkLen], bi = new byte[4];
        for (int b = 1; b <= blocks; b++) {
            bi[0] = (byte) (b >>> 24); bi[1] = (byte) (b >>> 16); bi[2] = (byte) (b >>> 8); bi[3] = (byte) b;
            mac.reset(); mac.update(salt); mac.update(bi);
            byte[] u = mac.doFinal(), t = java.util.Arrays.copyOf(u, u.length);
            for (int i = 1; i < iters; i++) {
                mac.reset(); u = mac.doFinal(u);
                for (int j = 0; j < t.length; j++) t[j] ^= u[j];
            }
            System.arraycopy(t, 0, dk, (b - 1) * 32, Math.min(32, dkLen - (b - 1) * 32));
        }
        return dk;
    }

    private static byte[] hmacSubkey(byte[] mk, String label) throws Exception {
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(mk, "HmacSHA256"));
        return mac.doFinal(label.getBytes("UTF-8"));
    }

    private static byte[] derivePinKey(String pin) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(("mytube_aes256_v2_" + pin).getBytes("UTF-8"));
    }

    private static byte[] derivePinKeyV3(Context ctx, String pin) throws Exception {
        String s = ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE).getString(KEY_PIN_SALT_V3, "");
        if (s == null || s.length() < 32) return null;
        return pbkdf2HmacSha256(pin, hexToBytes(s), PBKDF2_ITERS, 32);
    }

    private static void savePinV3(Context ctx, String pin) {
        try {
            byte[] salt = new byte[16]; new java.security.SecureRandom().nextBytes(salt);
            byte[] dk = pbkdf2HmacSha256(pin, salt, PBKDF2_ITERS, 32);
            String sHex = bytesToHexL(salt), hHex = bytesToHexL(dk);
            java.util.Arrays.fill(dk, (byte) 0);
            ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE).edit()
                .putString(KEY_PIN_SALT_V3, sHex).putString(KEY_PIN_HASH_V3, hHex).remove(KEY_PIN_HASH).apply();
        } catch (Throwable ignored) {}
    }

    private static boolean hasConfiguredPin(SharedPreferences sp) {
        if (sp == null) return false;
        String h3 = sp.getString(KEY_PIN_HASH_V3, ""), h2 = sp.getString(KEY_PIN_HASH, "");
        return (h3 != null && !h3.isEmpty()) || (h2 != null && !h2.isEmpty());
    }

    private static boolean verifyPinConstantTime(Context ctx, String pin) {
        if (ctx == null || pin == null || pin.isEmpty()) return false;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE);
        String h3 = sp.getString(KEY_PIN_HASH_V3, ""), s3 = sp.getString(KEY_PIN_SALT_V3, "");
        if (h3 != null && !h3.isEmpty() && s3 != null && s3.length() >= 32) {
            try {
                byte[] dk = pbkdf2HmacSha256(pin, hexToBytes(s3), PBKDF2_ITERS, 32);
                String c = bytesToHexL(dk); java.util.Arrays.fill(dk, (byte) 0);
                return MessageDigest.isEqual(c.getBytes("UTF-8"), h3.getBytes("UTF-8"));
            } catch (Throwable t) { return false; }
        }
        String leg = sp.getString(KEY_PIN_HASH, "");
        if (leg == null || leg.isEmpty()) return false;
        String cl = hashPinStatic(pin);
        if (cl.isEmpty()) return false;
        try { return MessageDigest.isEqual(cl.getBytes("UTF-8"), leg.getBytes("UTF-8")); } catch (Throwable t) { return false; }
    }

    private static void wrapAndSaveMasterKey(Context ctx, byte[] mk, String pin) {
        if (ctx == null || mk == null || mk.length != 32 || pin == null || pin.isEmpty()) return;
        byte[] dk = null;
        try {
            dk = derivePinKeyV3(ctx, pin);
            if (dk == null) { savePinV3(ctx, pin); dk = derivePinKeyV3(ctx, pin); }
            if (dk == null) return;
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(dk, "AES"));
            byte[] iv = c.getIV(), enc = c.doFinal(mk);
            byte[] comb = new byte[1 + iv.length + enc.length];
            comb[0] = (byte) iv.length;
            System.arraycopy(iv, 0, comb, 1, iv.length);
            System.arraycopy(enc, 0, comb, 1 + iv.length, enc.length);
            ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE).edit()
                .putString(KEY_WRAPPED_MK_V3, android.util.Base64.encodeToString(comb, android.util.Base64.NO_WRAP))
                .remove(KEY_WRAPPED_MK).apply();
        } catch (Throwable ignored) {
        } finally { if (dk != null) java.util.Arrays.fill(dk, (byte) 0); }
    }

    private static byte[] unwrapOrCreateMasterKey(Context ctx, String pin) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE);
        String b3 = sp.getString(KEY_WRAPPED_MK_V3, "");
        if (b3 != null && !b3.isEmpty()) {
            byte[] dk = null;
            try {
                dk = derivePinKeyV3(ctx, pin);
                if (dk != null) {
                    byte[] comb = android.util.Base64.decode(b3, android.util.Base64.NO_WRAP);
                    if (comb.length > 29) {
                        int ivLen = comb[0] & 0xFF;
                        byte[] iv = java.util.Arrays.copyOfRange(comb, 1, 1 + ivLen);
                        byte[] enc = java.util.Arrays.copyOfRange(comb, 1 + ivLen, comb.length);
                        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
                        c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(dk, "AES"), new javax.crypto.spec.GCMParameterSpec(128, iv));
                        return c.doFinal(enc);
                    }
                }
            } catch (Throwable t) { return null; }
            finally { if (dk != null) java.util.Arrays.fill(dk, (byte) 0); }
        }
        try {
            String b2 = sp.getString(KEY_WRAPPED_MK, "");
            if (b2 != null && !b2.isEmpty()) {
                byte[] comb = android.util.Base64.decode(b2, android.util.Base64.NO_WRAP);
                if (comb.length == 48) {
                    byte[] iv = java.util.Arrays.copyOfRange(comb, 0, 16), enc = java.util.Arrays.copyOfRange(comb, 16, 48);
                    javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
                    c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(derivePinKey(pin), "AES"), new javax.crypto.spec.IvParameterSpec(iv));
                    byte[] legMk = c.doFinal(enc);
                    wrapAndSaveMasterKey(ctx, legMk, pin);
                    return legMk;
                }
            }
            byte[] mk = new byte[32]; new java.security.SecureRandom().nextBytes(mk);
            wrapAndSaveMasterKey(ctx, mk, pin);
            return mk;
        } catch (Throwable t) { return null; }
    }

    private static void wipeMasterKey() {
        byte[] k = sMasterKey; sMasterKey = null;
        if (k != null) java.util.Arrays.fill(k, (byte) 0);
    }

    public static boolean isLockerBioEnabled(Context ctx) {
        if (ctx == null) return false;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE);
        if (!sp.getBoolean(KEY_BIO_ENABLED_V310, false)) return false;
        if (AppLockManager.getBiometricStatus(ctx) != AppLockManager.BIO_READY) return false;
        String enc = sp.getString(KEY_BIO_MK_V310, "");
        return enc != null && !enc.isEmpty();
    }

    private static boolean saveBioMasterKey(Context ctx, byte[] mk) {
        if (ctx == null || mk == null || mk.length != 32) return false;
        try {
            String b64 = android.util.Base64.encodeToString(mk, android.util.Base64.NO_WRAP);
            SecureStorageHelper.putSecretString(ctx, PREF_LOCKER, KEY_BIO_MK_V310, b64);
            String verify = SecureStorageHelper.getSecretString(ctx, PREF_LOCKER, KEY_BIO_MK_V310);
            if (verify != null && verify.equals(b64)) {
                ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE).edit().putBoolean(KEY_BIO_ENABLED_V310, true).apply();
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void clearBioMasterKey(Context ctx) {
        if (ctx == null) return;
        try {
            ctx.getSharedPreferences(PREF_LOCKER, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_BIO_ENABLED_V310, false)
                .remove(KEY_BIO_MK_V310)
                .apply();
        } catch (Throwable ignored) {}
    }

    private static byte[] unwrapBioMasterKey(Context ctx) {
        if (ctx == null) return null;
        try {
            String b64 = SecureStorageHelper.getSecretString(ctx, PREF_LOCKER, KEY_BIO_MK_V310);
            if (b64 == null || b64.isEmpty()) return null;
            byte[] mk = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP);
            return (mk != null && mk.length == 32) ? mk : null;
        } catch (Throwable ignored) { return null; }
    }

    private static boolean hasMagic(File f, byte[] magic, long minLen) {
        if (f == null || !f.exists() || f.length() < minLen) return false;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] h = new byte[4];
            return in.read(h) == 4 && h[0] == magic[0] && h[1] == magic[1] && h[2] == magic[2] && h[3] == magic[3];
        } catch (Throwable ignored) { return false; }
    }

    private static boolean isEncryptedVaultFile(File f) {
        return hasMagic(f, VAULT_MAGIC_V3, 52L) || hasMagic(f, VAULT_MAGIC, 20L);
    }

    private static boolean encryptStreamToVault(InputStream in, File dst, byte[] key) {
        if (in == null || dst == null || key == null || key.length != 32) return false;
        byte[] ek = null, mk = null;
        try (FileOutputStream fos = new FileOutputStream(dst)) {
            ek = hmacSubkey(key, "mt_v3_enc"); mk = hmacSubkey(key, "mt_v3_mac");
            byte[] iv = new byte[16]; new java.security.SecureRandom().nextBytes(iv);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(ek, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(mk, "HmacSHA256"));
            fos.write(VAULT_MAGIC_V3); mac.update(VAULT_MAGIC_V3);
            fos.write(iv); mac.update(iv);
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) {
                byte[] ct = c.update(buf, 0, n);
                if (ct != null && ct.length > 0) { fos.write(ct); mac.update(ct); }
            }
            byte[] tail = c.doFinal();
            if (tail != null && tail.length > 0) { fos.write(tail); mac.update(tail); }
            fos.write(mac.doFinal()); fos.flush();
            return dst.exists() && dst.length() >= 52L;
        } catch (Throwable t) {
            try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
            return false;
        } finally {
            if (ek != null) java.util.Arrays.fill(ek, (byte) 0);
            if (mk != null) java.util.Arrays.fill(mk, (byte) 0);
        }
    }

    private static boolean decryptVaultToFile(File src, File dst, byte[] key) {
        if (src == null || !src.exists() || dst == null) return false;
        if (hasMagic(src, VAULT_MAGIC_V3, 52L)) {
            if (key == null || key.length != 32) return false;
            byte[] ek = null, mk = null; long len = src.length();
            try {
                ek = hmacSubkey(key, "mt_v3_enc"); mk = hmacSubkey(key, "mt_v3_mac");
                javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
                mac.init(new javax.crypto.spec.SecretKeySpec(mk, "HmacSHA256"));
                byte[] tag = new byte[32], buf = new byte[65536];
                try (FileInputStream fis = new FileInputStream(src)) {
                    long rem = len - 32L;
                    while (rem > 0) {
                        int n = fis.read(buf, 0, (int) Math.min(buf.length, rem));
                        if (n <= 0) return false;
                        mac.update(buf, 0, n); rem -= n;
                    }
                    int tr = 0;
                    while (tr < 32) { int n = fis.read(tag, tr, 32 - tr); if (n <= 0) return false; tr += n; }
                }
                if (!MessageDigest.isEqual(mac.doFinal(), tag)) return false;
                try (FileInputStream fis = new FileInputStream(src); FileOutputStream fos = new FileOutputStream(dst)) {
                    byte[] hdr = new byte[4], iv = new byte[16];
                    if (fis.read(hdr) != 4 || fis.read(iv) != 16) return false;
                    javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
                    c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(ek, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
                    long remCt = len - 52L;
                    while (remCt > 0) {
                        int n = fis.read(buf, 0, (int) Math.min(buf.length, remCt));
                        if (n <= 0) return false;
                        byte[] pt = c.update(buf, 0, n);
                        if (pt != null && pt.length > 0) fos.write(pt);
                        remCt -= n;
                    }
                    byte[] tail = c.doFinal();
                    if (tail != null && tail.length > 0) fos.write(tail);
                    fos.flush();
                }
                return dst.exists();
            } catch (Throwable t) {
                try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
                return false;
            } finally {
                if (ek != null) java.util.Arrays.fill(ek, (byte) 0);
                if (mk != null) java.util.Arrays.fill(mk, (byte) 0);
            }
        }
        if (!hasMagic(src, VAULT_MAGIC, 20L)) {
            try (FileInputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return dst.exists() && dst.length() > 0;
            } catch (Throwable t) {
                try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
                return false;
            }
        }
        if (key == null || key.length != 32) return false;
        try (FileInputStream fis = new FileInputStream(src); FileOutputStream fos = new FileOutputStream(dst)) {
            byte[] hdr = new byte[4], iv = new byte[16];
            if (fis.read(hdr) != 4 || fis.read(iv) != 16) return false;
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
            try (javax.crypto.CipherInputStream cis = new javax.crypto.CipherInputStream(fis, c)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = cis.read(buf)) > 0) fos.write(buf, 0, n);
            }
            return dst.exists() && dst.length() > 0;
        } catch (Throwable t) {
            try { if (dst.exists()) dst.delete(); } catch (Throwable ignored) {}
            return false;
        }
    }

    public static void cleanStaleVaultTempFiles(Context ctx) {
        cleanVaultTempFiles(ctx);
    }

    private static void secureDeleteTempFile(File f) {
        if (f == null || !f.exists() || !f.isFile()) return;
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "rw")) {
            long sz = Math.min(raf.length(), 4096L);
            if (sz > 0) raf.write(new byte[(int) sz]);
        } catch (Throwable ignored) {}
        try { f.delete(); } catch (Throwable ignored) {}
    }

    private static void cleanVaultTempFiles(Context ctx) {
        if (ctx == null) return;
        try {
            File[] fs = ctx.getCacheDir().listFiles();
            if (fs == null) return;
            for (File f : fs) {
                if (f != null && f.isFile() && f.getName().startsWith("vplay_")) {
                    secureDeleteTempFile(f);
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

    private String hashPin(String pin) { return hashPinStatic(pin); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cleanVaultTempFiles(this);
        try { getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
        rootContainer = new LinearLayout(this);
        rootContainer.setOrientation(LinearLayout.VERTICAL);
        rootContainer.setBackgroundColor(Color.parseColor("#0D1118"));
        setContentView(rootContainer);
        ThemeSyncManager.attachLiveThemeObserver(this, rootContainer);
        showPinScreen(false);
    }

    private void cancelLockerBioPrompt() {
        android.os.CancellationSignal sig = activeLockerBioSig;
        activeLockerBioSig = null;
        if (sig != null) { try { sig.cancel(); } catch (Throwable ignored) {} }
    }

    private void launchLockerBiometricUnlock(final boolean userTapped) {
        if (isFinishing() || changingPin || isVaultUnlockedV92) return;
        if (!isLockerBioEnabled(this)) return;
        SharedPreferences sp = getSharedPreferences(PREF_LOCKER, MODE_PRIVATE);
        long nowMs = System.currentTimeMillis();
        long lockUntil = sp.getLong(KEY_LOCK_UNTIL, 0L);
        if (nowMs < lockUntil) {
            if (userTapped && pinHintTv != null) {
                long secLeft = Math.max(1L, (lockUntil - nowMs + 999L) / 1000L);
                pinHintTv.setText("Locker locked! " + secLeft + " sec baad try karein.");
                pinHintTv.setTextColor(Color.parseColor("#EF5350"));
            }
            return;
        }
        cancelLockerBioPrompt();
        activeLockerBioSig = AppLockManager.authenticate(
            this,
            "Private Locker Unlock",
            "Fingerprint se apna encrypted vault kholein",
            "Use PIN",
            false,
            new AppLockManager.AuthListener() {
                @Override public void onSuccess() {
                    activeLockerBioSig = null;
                    if (isFinishing() || isVaultUnlockedV92) return;
                    byte[] mk = unwrapBioMasterKey(PrivateLockerActivity.this);
                    if (mk != null && mk.length == 32) {
                        getSharedPreferences(PREF_LOCKER, MODE_PRIVATE).edit()
                            .putInt(KEY_FAIL_CNT, 0).putLong(KEY_LOCK_UNTIL, 0L).apply();
                        sMasterKey = mk;
                        enteredPin = "";
                        migrateLegacyLockerIfNeeded();
                        showVaultScreen();
                    } else {
                        clearBioMasterKey(PrivateLockerActivity.this);
                        Toast.makeText(PrivateLockerActivity.this, "Fingerprint key reset hui — 4-digit PIN dalein", Toast.LENGTH_SHORT).show();
                    }
                }
                @Override public void onFailedAttempt() {
                    if (pinHintTv != null) pinHintTv.setText("Fingerprint match nahi hua — dobara touch karein ya PIN dalein");
                }
                @Override public void onError(int code, String message) {
                    activeLockerBioSig = null;
                    if (userTapped && code != 10 && code != 13 && pinHintTv != null && message != null) {
                        pinHintTv.setText(message);
                    }
                }
                @Override public void onRequestLegacyDeviceCred() { activeLockerBioSig = null; }
            }
        );
    }

    @Override
    protected void onPause() {
        cancelLockerBioPrompt();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        cancelLockerBioPrompt();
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

        boolean hasPin = hasConfiguredPin(getSharedPreferences(PREF_LOCKER, MODE_PRIVATE));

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

        if (!isChange && hasPin && isLockerBioEnabled(this)) {
            Button bioBtn = makeBtn("Fingerprint Se Unlock Karein", "#00897B");
            bioBtn.setTextSize(14);
            bioBtn.setOnClickListener(v -> launchLockerBiometricUnlock(true));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
            blp.setMargins(0, 0, 0, dp(8));
            rootContainer.addView(bioBtn, blp);
            mainHandler.postDelayed(() -> launchLockerBiometricUnlock(false), 180L);
        }

        Button backBtn = makeBtn("Band Karo", "#37474F");
        backBtn.setOnClickListener(v -> {
            cancelLockerBioPrompt();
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
            boolean hasSavedPin = hasConfiguredPin(sp);

            if (changingPin || !hasSavedPin) {
                if (firstSetupPin.isEmpty()) {
                    firstSetupPin = enteredPin;
                    enteredPin = "";
                    updatePinDots();
                    pinTitleTv.setText("PIN Confirm Karein");
                    pinHintTv.setText("Wahi 4-digit PIN dubara dalein");
                } else {
                    if (firstSetupPin.equals(enteredPin)) {
                        savePinV3(this, enteredPin);
                        if (changingPin && sMasterKey != null) {
                            wrapAndSaveMasterKey(this, sMasterKey, enteredPin);
                            if (isLockerBioEnabled(this)) saveBioMasterKey(this, sMasterKey);
                        } else {
                            sMasterKey = unwrapOrCreateMasterKey(this, enteredPin);
                        }
                        firstSetupPin = ""; enteredPin = ""; changingPin = false;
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
                if (verifyPinConstantTime(this, enteredPin)) {
                    sp.edit().putInt(KEY_FAIL_CNT, 0).putLong(KEY_LOCK_UNTIL, 0L).apply();
                    sMasterKey = unwrapOrCreateMasterKey(this, enteredPin);
                    enteredPin = "";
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

        if (AppLockManager.getBiometricStatus(this) == AppLockManager.BIO_READY) {
            final Button fpBtn = makeBtn(isLockerBioEnabled(this) ? "FP: ON" : "FP: OFF", isLockerBioEnabled(this) ? "#00897B" : "#37474F");
            fpBtn.setTextSize(11);
            fpBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
            fpBtn.setOnClickListener(v -> {
                if (isLockerBioEnabled(this)) {
                    clearBioMasterKey(this);
                    fpBtn.setText("FP: OFF");
                    GradientDrawable gd = new GradientDrawable(); gd.setColor(Color.parseColor("#37474F")); gd.setCornerRadius(dp(10));
                    fpBtn.setBackground(gd);
                    Toast.makeText(this, "Locker Fingerprint OFF ho gaya", Toast.LENGTH_SHORT).show();
                } else {
                    if (sMasterKey == null || sMasterKey.length != 32) {
                        Toast.makeText(this, "Pehle PIN se unlock karein", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    cancelLockerBioPrompt();
                    activeLockerBioSig = AppLockManager.authenticate(
                        this,
                        "Enable Locker Fingerprint",
                        "Apna fingerprint confirm karke 1-tap vault unlock ON karein",
                        "Cancel",
                        false,
                        new AppLockManager.AuthListener() {
                            @Override public void onSuccess() {
                                activeLockerBioSig = null;
                                if (saveBioMasterKey(PrivateLockerActivity.this, sMasterKey)) {
                                    fpBtn.setText("FP: ON");
                                    GradientDrawable gd = new GradientDrawable(); gd.setColor(Color.parseColor("#00897B")); gd.setCornerRadius(dp(10));
                                    fpBtn.setBackground(gd);
                                    Toast.makeText(PrivateLockerActivity.this, "Locker Fingerprint ON ho gaya!", Toast.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(PrivateLockerActivity.this, "Keystore error — PIN se continue karein", Toast.LENGTH_SHORT).show();
                                }
                            }
                            @Override public void onFailedAttempt() {
                                Toast.makeText(PrivateLockerActivity.this, "Fingerprint match nahi hua", Toast.LENGTH_SHORT).show();
                            }
                            @Override public void onError(int code, String message) { activeLockerBioSig = null; }
                            @Override public void onRequestLegacyDeviceCred() { activeLockerBioSig = null; }
                        }
                    );
                }
            });
            LinearLayout.LayoutParams fplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            fplp.setMargins(0, 0, dp(6), 0);
            vaultHeadBar.addView(fpBtn, fplp);
        }

        Button pinBtn = makeBtn("PIN", "#263238");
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

        LinearLayout bkRow = new LinearLayout(this); bkRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bkrp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36));
        bkrp.setMargins(0, dp(6), 0, 0);
        Button expBtn = makeBtn("Export Backup", "#00695C"); expBtn.setTextSize(11.5f);
        expBtn.setOnClickListener(v -> promptBackupExport());
        bkRow.addView(expBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        Button impBtn = makeBtn("Import Backup", "#4527A0"); impBtn.setTextSize(11.5f);
        impBtn.setOnClickListener(v -> promptBackupImportPicker());
        LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        iblp.setMargins(dp(8), 0, 0, 0); bkRow.addView(impBtn, iblp);
        rootContainer.addView(bkRow, bkrp);
        vaultListView = new android.widget.ListView(this);
        vaultListView.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        vaultListView.setDividerHeight(dp(8)); vaultListView.setPadding(0, dp(8), 0, dp(8)); vaultListView.setClipToPadding(false);
        vaultAdapter = createVaultAdapter(); vaultListView.setAdapter(vaultAdapter);
        rootContainer.addView(vaultListView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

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
        if (requestCode == REQ_EXPORT_BACKUP) {
            String pwd = pendingExportPwd; pendingExportPwd = null;
            if (isVaultUnlockedV92 && resultCode == RESULT_OK && data != null && data.getData() != null && pwd != null) performEncryptedBackupExport(data.getData(), pwd);
            return;
        }
        if (requestCode == REQ_IMPORT_BACKUP) {
            if (isVaultUnlockedV92 && resultCode == RESULT_OK && data != null && data.getData() != null) promptBackupImportPassword(data.getData());
            return;
        }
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

        infoTxt.setText(lockedItems.isEmpty() ? "Private Locker khali hai — yahan rakhi files Gallery mein nahi dikhengi." : (lockedItems.size() + " hidden files locked hain (Gallery se safe)"));
        updateVaultSelUi();
        if (vaultAdapter != null) vaultAdapter.notifyDataSetChanged();
    }

    private static class VaultVH { TextView chk, badge, nm, meta; Button unhideBtn; }

    private android.widget.BaseAdapter createVaultAdapter() {
        return new android.widget.BaseAdapter() {
            @Override public int getCount() { return lockedItems.size(); }
            @Override public Object getItem(int pos) { return lockedItems.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                final LockedItem it = lockedItems.get(pos);
                final boolean isSel = vaultSelectMode && selectedVaultNames.contains(it.file.getName());
                LinearLayout card; VaultVH vh;
                if (cv instanceof LinearLayout && cv.getTag() instanceof VaultVH) {
                    card = (LinearLayout) cv; vh = (VaultVH) cv.getTag();
                } else {
                    card = new LinearLayout(PrivateLockerActivity.this);
                    card.setOrientation(LinearLayout.HORIZONTAL); card.setGravity(Gravity.CENTER_VERTICAL);
                    card.setPadding(dp(10), dp(10), dp(10), dp(10));
                    vh = new VaultVH();
                    vh.chk = new TextView(PrivateLockerActivity.this);
                    vh.chk.setTextColor(Color.WHITE); vh.chk.setTextSize(13);
                    vh.chk.setTypeface(null, android.graphics.Typeface.BOLD); vh.chk.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams cklp = new LinearLayout.LayoutParams(dp(24), dp(24));
                    cklp.setMargins(0, 0, dp(8), 0); card.addView(vh.chk, cklp);
                    vh.badge = new TextView(PrivateLockerActivity.this);
                    vh.badge.setTextColor(Color.WHITE); vh.badge.setTextSize(14); vh.badge.setGravity(Gravity.CENTER);
                    GradientDrawable bbg = new GradientDrawable(); bbg.setColor(Color.parseColor("#2E3B55")); bbg.setCornerRadius(dp(8));
                    vh.badge.setBackground(bbg); card.addView(vh.badge, new LinearLayout.LayoutParams(dp(46), dp(46)));
                    LinearLayout col = new LinearLayout(PrivateLockerActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(10), 0, dp(8), 0);
                    vh.nm = new TextView(PrivateLockerActivity.this);
                    vh.nm.setTextColor(Color.WHITE); vh.nm.setTextSize(13);
                    vh.nm.setMaxLines(2); vh.nm.setEllipsize(TextUtils.TruncateAt.END); col.addView(vh.nm);
                    vh.meta = new TextView(PrivateLockerActivity.this);
                    vh.meta.setTextColor(Color.parseColor("#90A4AE")); vh.meta.setTextSize(11); col.addView(vh.meta);
                    card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    vh.unhideBtn = makeBtn("Unhide", "#2E7D32");
                    vh.unhideBtn.setTextSize(11); vh.unhideBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
                    card.addView(vh.unhideBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
                    card.setTag(vh);
                }
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor(isSel ? "#2E2216" : "#1A2233")); bg.setCornerRadius(dp(10));
                if (isSel) bg.setStroke(dp(2), Color.parseColor("#FF8800"));
                card.setBackground(bg);
                vh.chk.setVisibility(vaultSelectMode ? View.VISIBLE : View.GONE);
                if (vaultSelectMode) {
                    vh.chk.setText(isSel ? "✓" : "");
                    GradientDrawable cbg = new GradientDrawable(); cbg.setShape(GradientDrawable.OVAL);
                    cbg.setColor(isSel ? Color.parseColor("#FF8800") : Color.TRANSPARENT);
                    cbg.setStroke(dp(2), isSel ? Color.parseColor("#FF8800") : Color.parseColor("#78909C"));
                    vh.chk.setBackground(cbg);
                }
                vh.badge.setText("video".equals(it.type) ? "▶" : ("audio".equals(it.type) ? "♪" : ("photo".equals(it.type) ? "IMG" : "FILE")));
                vh.nm.setText(it.origName);
                vh.meta.setText(String.format(Locale.US, "%.1f MB • %s", it.size / 1048576.0, new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date(it.lockedAt))));
                vh.unhideBtn.setVisibility(vaultSelectMode ? View.GONE : View.VISIBLE);
                card.setClickable(true); card.setLongClickable(true);
                if (vaultSelectMode) {
                    card.setOnClickListener(v -> {
                        String k = it.file.getName();
                        if (selectedVaultNames.contains(k)) selectedVaultNames.remove(k); else selectedVaultNames.add(k);
                        updateVaultSelUi(); notifyDataSetChanged();
                    });
                    card.setOnLongClickListener(null);
                } else {
                    vh.unhideBtn.setOnClickListener(v -> unhideItem(it));
                    card.setOnClickListener(v -> showLockedActions(it));
                    card.setOnLongClickListener(v -> { vaultSelectMode = true; selectedVaultNames.add(it.file.getName()); updateVaultSelUi(); notifyDataSetChanged(); return true; });
                }
                return card;
            }
        };
    }

    private void promptBackupExport() {
        if (sMasterKey == null) { Toast.makeText(this, "Pehle unlock karein", Toast.LENGTH_SHORT).show(); return; }
        if (lockedItems.isEmpty()) { Toast.makeText(this, "Locker khali hai", Toast.LENGTH_SHORT).show(); return; }
        LinearLayout wrap = new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL); wrap.setPadding(dp(18), dp(10), dp(18), 0);
        android.widget.EditText et1 = new android.widget.EditText(this), et2 = new android.widget.EditText(this);
        et1.setHint("Backup Password (min 4 chars)"); et1.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et2.setHint("Confirm Password"); et2.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        wrap.addView(et1); wrap.addView(et2);
        new AlertDialog.Builder(this).setTitle("Encrypted Locker Backup")
            .setMessage("Yeh password yaad rakhein — restore ke liye yahi lagega.")
            .setView(wrap).setPositiveButton("Save", (d, w) -> {
                String p1 = et1.getText() != null ? et1.getText().toString() : "", p2 = et2.getText() != null ? et2.getText().toString() : "";
                if (p1.length() < 4) { Toast.makeText(this, "Min 4 character password dalein", Toast.LENGTH_SHORT).show(); return; }
                if (!p1.equals(p2)) { Toast.makeText(this, "Passwords match nahi hue!", Toast.LENGTH_SHORT).show(); return; }
                pendingExportPwd = p1;
                try {
                    Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    it.addCategory(Intent.CATEGORY_OPENABLE); it.setType("application/octet-stream");
                    it.putExtra(Intent.EXTRA_TITLE, "MyTube_Locker_" + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date()) + ".mtbak");
                    startActivityForResult(it, REQ_EXPORT_BACKUP);
                } catch (Throwable t) { pendingExportPwd = null; Toast.makeText(this, "Picker nahi khul paya", Toast.LENGTH_SHORT).show(); }
            }).setNegativeButton("Cancel", null).show();
    }

    private void promptBackupImportPicker() {
        if (sMasterKey == null) { Toast.makeText(this, "Pehle unlock karein", Toast.LENGTH_SHORT).show(); return; }
        try {
            Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT); it.addCategory(Intent.CATEGORY_OPENABLE); it.setType("*/*");
            startActivityForResult(it, REQ_IMPORT_BACKUP);
        } catch (Throwable t) { Toast.makeText(this, "Picker nahi khul paya", Toast.LENGTH_SHORT).show(); }
    }

    private void performEncryptedBackupExport(final Uri dstUri, final String pwd) {
        if (dstUri == null || pwd == null || pwd.length() < 4 || sMasterKey == null) return;
        final byte[] kc = java.util.Arrays.copyOf(sMasterKey, sMasterKey.length);
        final List<LockedItem> itemsSnap = new ArrayList<>(lockedItems);
        Toast.makeText(this, itemsSnap.size() + " files backup ho rahi hain...", Toast.LENGTH_SHORT).show();
        pool.execute(() -> {
            File tmpZip = new File(getCacheDir(), "bk_out_" + System.currentTimeMillis() + ".zip");
            File tmpDec = new File(getCacheDir(), "bk_dec_" + System.currentTimeMillis() + ".bin");
            byte[] bk = null, ek = null, mk = null; boolean ok = false; int cnt = 0;
            try {
                org.json.JSONArray man = new org.json.JSONArray();
                try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(tmpZip)))) {
                    byte[] buf = new byte[65536];
                    for (LockedItem it : itemsSnap) {
                        if (tmpDec.exists()) tmpDec.delete();
                        if (!decryptVaultToFile(it.file, tmpDec, kc)) continue;
                        String en = "e_" + cnt + ".bin";
                        zos.putNextEntry(new java.util.zip.ZipEntry(en));
                        try (FileInputStream fis = new FileInputStream(tmpDec)) { int n; while ((n = fis.read(buf)) > 0) zos.write(buf, 0, n); }
                        zos.closeEntry();
                        JSONObject o = new JSONObject();
                        o.put("entry", en); o.put("origName", it.origName); o.put("origPath", it.origPath);
                        o.put("type", it.type); o.put("mime", it.mime); o.put("lockedAt", it.lockedAt);
                        man.put(o); cnt++;
                    }
                    if (cnt == 0) throw new Exception("Empty");
                    zos.putNextEntry(new java.util.zip.ZipEntry("manifest.json"));
                    zos.write(man.toString().getBytes("UTF-8")); zos.closeEntry(); zos.finish();
                }
                byte[] salt = new byte[16], iv = new byte[16];
                java.security.SecureRandom sr = new java.security.SecureRandom(); sr.nextBytes(salt); sr.nextBytes(iv);
                bk = pbkdf2HmacSha256(pwd, salt, PBKDF2_ITERS, 32); ek = hmacSubkey(bk, "mt_bk_enc"); mk = hmacSubkey(bk, "mt_bk_mac");
                javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
                c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(ek, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
                javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
                mac.init(new javax.crypto.spec.SecretKeySpec(mk, "HmacSHA256"));
                try (java.io.OutputStream out = getContentResolver().openOutputStream(dstUri); FileInputStream zis = new FileInputStream(tmpZip)) {
                    if (out == null) throw new Exception("Stream null");
                    out.write(BACKUP_MAGIC); mac.update(BACKUP_MAGIC); out.write(salt); mac.update(salt); out.write(iv); mac.update(iv);
                    byte[] buf = new byte[65536]; int n;
                    while ((n = zis.read(buf)) > 0) { byte[] ct = c.update(buf, 0, n); if (ct != null && ct.length > 0) { out.write(ct); mac.update(ct); } }
                    byte[] tail = c.doFinal(); if (tail != null && tail.length > 0) { out.write(tail); mac.update(tail); }
                    out.write(mac.doFinal()); out.flush();
                }
                ok = true;
            } catch (Throwable ignored) { ok = false; }
            finally {
                java.util.Arrays.fill(kc, (byte) 0);
                if (bk != null) java.util.Arrays.fill(bk, (byte) 0);
                if (ek != null) java.util.Arrays.fill(ek, (byte) 0);
                if (mk != null) java.util.Arrays.fill(mk, (byte) 0);
                try { if (tmpZip.exists()) tmpZip.delete(); } catch (Throwable ignored) {}
                try { if (tmpDec.exists()) tmpDec.delete(); } catch (Throwable ignored) {}
            }
            final boolean fOk = ok; final int fCnt = cnt;
            mainHandler.post(() -> { if (!isFinishing()) Toast.makeText(this, fOk ? ("Backup saved (" + fCnt + " files)") : "Backup fail hua", Toast.LENGTH_LONG).show(); });
        });
    }

    private void promptBackupImportPassword(final Uri srcUri) {
        if (srcUri == null) return;
        android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("Backup Password Dalein");
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout wrap = new LinearLayout(this); wrap.setPadding(dp(18), dp(10), dp(18), 0);
        wrap.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this).setTitle("Backup Restore Karein").setView(wrap)
            .setPositiveButton("Restore", (d, w) -> {
                String p = et.getText() != null ? et.getText().toString() : "";
                if (p.isEmpty()) Toast.makeText(this, "Password zaroori hai", Toast.LENGTH_SHORT).show();
                else performEncryptedBackupImport(srcUri, p);
            }).setNegativeButton("Cancel", null).show();
    }

    private void performEncryptedBackupImport(final Uri srcUri, final String pwd) {
        if (srcUri == null || pwd == null || pwd.isEmpty() || sMasterKey == null) return;
        final byte[] kc = java.util.Arrays.copyOf(sMasterKey, sMasterKey.length);
        Toast.makeText(this, "Backup verify & restore ho raha hai...", Toast.LENGTH_SHORT).show();
        pool.execute(() -> {
            File tmpIn = new File(getCacheDir(), "bk_in_" + System.currentTimeMillis() + ".mtbak");
            File tmpZip = new File(getCacheDir(), "bk_uz_" + System.currentTimeMillis() + ".zip");
            byte[] bk = null, ek = null, mk = null; int res = 0; String err = null;
            try {
                try (InputStream is = getContentResolver().openInputStream(srcUri); FileOutputStream fos = new FileOutputStream(tmpIn)) {
                    if (is == null) throw new Exception("File open fail");
                    byte[] buf = new byte[65536]; int n; while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
                }
                long len = tmpIn.length();
                if (len < 68L || !hasMagic(tmpIn, BACKUP_MAGIC, 68L)) throw new Exception("Invalid .mtbak backup");
                byte[] hdr = new byte[4], salt = new byte[16], iv = new byte[16], tag = new byte[32];
                try (FileInputStream fis = new FileInputStream(tmpIn)) {
                    if (fis.read(hdr) != 4 || fis.read(salt) != 16 || fis.read(iv) != 16) throw new Exception("Corrupt header");
                }
                bk = pbkdf2HmacSha256(pwd, salt, PBKDF2_ITERS, 32); ek = hmacSubkey(bk, "mt_bk_enc"); mk = hmacSubkey(bk, "mt_bk_mac");
                javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
                mac.init(new javax.crypto.spec.SecretKeySpec(mk, "HmacSHA256"));
                byte[] buf = new byte[65536];
                try (FileInputStream fis = new FileInputStream(tmpIn)) {
                    long rem = len - 32L;
                    while (rem > 0) { int n = fis.read(buf, 0, (int) Math.min(buf.length, rem)); if (n <= 0) throw new Exception("Read fail"); mac.update(buf, 0, n); rem -= n; }
                    int tr = 0; while (tr < 32) { int n = fis.read(tag, tr, 32 - tr); if (n <= 0) throw new Exception("Tag fail"); tr += n; }
                }
                if (!MessageDigest.isEqual(mac.doFinal(), tag)) throw new Exception("Galat password ya tampered backup!");
                try (FileInputStream fis = new FileInputStream(tmpIn); FileOutputStream zos = new FileOutputStream(tmpZip)) {
                    byte[] sk = new byte[36]; int sr = 0;
                    while (sr < 36) { int n = fis.read(sk, sr, 36 - sr); if (n <= 0) throw new Exception("Skip fail"); sr += n; }
                    javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
                    c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(ek, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
                    long remCt = len - 68L;
                    while (remCt > 0) {
                        int n = fis.read(buf, 0, (int) Math.min(buf.length, remCt)); if (n <= 0) throw new Exception("Decrypt fail");
                        byte[] pt = c.update(buf, 0, n); if (pt != null && pt.length > 0) zos.write(pt); remCt -= n;
                    }
                    byte[] tail = c.doFinal(); if (tail != null && tail.length > 0) zos.write(tail); zos.flush();
                }
                try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(tmpZip)) {
                    java.util.zip.ZipEntry me = zf.getEntry("manifest.json"); if (me == null) throw new Exception("Manifest missing");
                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                    try (InputStream mis = zf.getInputStream(me)) { int n; while ((n = mis.read(buf)) > 0) baos.write(buf, 0, n); }
                    org.json.JSONArray arr = new org.json.JSONArray(new String(baos.toByteArray(), "UTF-8"));
                    File dir = getLockerDir(this); SharedPreferences.Editor ed = getSharedPreferences(PREF_LOCKER, MODE_PRIVATE).edit();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i); String en = o.optString("entry", "");
                        if (!en.matches("e_\\d+\\.bin")) continue;
                        java.util.zip.ZipEntry ze = zf.getEntry(en); if (ze == null) continue;
                        String vn = "lk_" + System.currentTimeMillis() + "_" + res + ".vault"; File dst = new File(dir, vn);
                        boolean okE; try (InputStream zin = zf.getInputStream(ze)) { okE = encryptStreamToVault(zin, dst, kc); }
                        if (okE) {
                            JSONObject m = new JSONObject();
                            m.put("origName", o.optString("origName", vn));
                            m.put("origPath", o.optString("origPath", new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube/" + o.optString("origName", vn)).getAbsolutePath()));
                            m.put("type", o.optString("type", "file")); m.put("mime", o.optString("mime", "*/*"));
                            m.put("lockedAt", o.optLong("lockedAt", System.currentTimeMillis()));
                            ed.putString("item_" + vn, m.toString()); res++;
                        }
                    }
                    ed.apply();
                }
            } catch (Throwable t) { err = t.getMessage() != null ? t.getMessage() : "Restore failed"; }
            finally {
                java.util.Arrays.fill(kc, (byte) 0);
                if (bk != null) java.util.Arrays.fill(bk, (byte) 0);
                if (ek != null) java.util.Arrays.fill(ek, (byte) 0);
                if (mk != null) java.util.Arrays.fill(mk, (byte) 0);
                try { if (tmpIn.exists()) tmpIn.delete(); } catch (Throwable ignored) {}
                try { if (tmpZip.exists()) tmpZip.delete(); } catch (Throwable ignored) {}
            }
            final int fRes = res; final String fErr = err;
            mainHandler.post(() -> {
                if (isFinishing()) return;
                if (fErr != null && fRes == 0) Toast.makeText(this, fErr, Toast.LENGTH_LONG).show();
                else { Toast.makeText(this, fRes + " file(s) restore ho gayi!", Toast.LENGTH_LONG).show(); scanAndRenderVault(); }
            });
        });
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
                secureDeleteTempFile(tmp);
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
        try { return bytesToHexL(java.security.MessageDigest.getInstance("SHA-256").digest(("mytube_salt_70_" + pin).getBytes("UTF-8"))); }
        catch (Throwable t) { return ""; }
    }

    public static void verifyPinAndRun(final android.content.Context ctx, final String title, final Runnable onOk) {
        if (ctx == null || onOk == null) return;
        final android.content.SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, android.content.Context.MODE_PRIVATE);
        if (!hasConfiguredPin(sp)) {
            new android.app.AlertDialog.Builder(ctx)
                .setTitle("PIN Set Nahi Hai")
                .setMessage("Bina PIN dale Private Locker mein file add nahi kar sakte. Pehle Private Locker khol kar apna PIN set karein.")
                .setPositiveButton("OK", null)
                .show();
            return;
        }
        long nowMs = System.currentTimeMillis(), lockUntil = sp.getLong(KEY_LOCK_UNTIL, 0L);
        if (nowMs >= lockUntil && (ctx instanceof Activity) && !((Activity) ctx).isFinishing() && isLockerBioEnabled(ctx)) {
            AppLockManager.authenticate(
                (Activity) ctx,
                title != null ? title : "Private Locker Verify",
                "Fingerprint se verify karein (ya Use PIN dabayein)",
                "Use PIN",
                false,
                new AppLockManager.AuthListener() {
                    @Override public void onSuccess() {
                        byte[] mk = unwrapBioMasterKey(ctx);
                        if (mk != null && mk.length == 32) {
                            sp.edit().putInt(KEY_FAIL_CNT, 0).putLong(KEY_LOCK_UNTIL, 0L).apply();
                            boolean alreadyOpen = (sMasterKey != null);
                            if (!alreadyOpen) sMasterKey = mk;
                            try { onOk.run(); } finally { if (!alreadyOpen) wipeMasterKey(); }
                        } else {
                            clearBioMasterKey(ctx);
                            showPinVerifyDialogOnly(ctx, title, onOk);
                        }
                    }
                    @Override public void onFailedAttempt() {}
                    @Override public void onError(int code, String message) {
                        if (code == 13 || code == 10) showPinVerifyDialogOnly(ctx, title, onOk);
                        else if (code != 5) showPinVerifyDialogOnly(ctx, title, onOk);
                    }
                    @Override public void onRequestLegacyDeviceCred() { showPinVerifyDialogOnly(ctx, title, onOk); }
                }
            );
            return;
        }
        showPinVerifyDialogOnly(ctx, title, onOk);
    }

    private static void showPinVerifyDialogOnly(final android.content.Context ctx, final String title, final Runnable onOk) {
        final android.content.SharedPreferences sp = ctx.getSharedPreferences(PREF_LOCKER, android.content.Context.MODE_PRIVATE);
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
                long nowMs = System.currentTimeMillis(), lockUntil = sp.getLong(KEY_LOCK_UNTIL, 0L);
                if (nowMs < lockUntil) {
                    android.widget.Toast.makeText(ctx, "Locker locked! " + Math.max(1L, (lockUntil - nowMs + 999L) / 1000L) + " sec baad try karein.", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                String pin = et.getText() != null ? et.getText().toString().trim() : "";
                if (!pin.isEmpty() && verifyPinConstantTime(ctx, pin)) {
                    sp.edit().putInt(KEY_FAIL_CNT, 0).putLong(KEY_LOCK_UNTIL, 0L).apply();
                    boolean alreadyOpen = (sMasterKey != null);
                    if (!alreadyOpen) sMasterKey = unwrapOrCreateMasterKey(ctx, pin);
                    try { onOk.run(); } finally { if (!alreadyOpen) wipeMasterKey(); }
                } else {
                    int fails = sp.getInt(KEY_FAIL_CNT, 0) + 1;
                    if (fails >= 5) {
                        sp.edit().putInt(KEY_FAIL_CNT, 0).putLong(KEY_LOCK_UNTIL, nowMs + 30000L).apply();
                        android.widget.Toast.makeText(ctx, "5 galat PIN! 30 sec locked.", android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        sp.edit().putInt(KEY_FAIL_CNT, fails).apply();
                        android.widget.Toast.makeText(ctx, "Galat PIN! (" + (5 - fails) + " attempts bache)", android.widget.Toast.LENGTH_SHORT).show();
                    }
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

}
