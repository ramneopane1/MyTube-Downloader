package com.clipflowapps.clipflowsaver;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class SecureStorageHelper {
    private static final String KS = "AndroidKeyStore";
    private static final String ALIAS = "mytube_sec_pref_key_v1";
    private static final String PREFIX = "ENC1:";
    private static final String XFORM = "AES/GCM/NoPadding";

    private static synchronized SecretKey getKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KS);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            KeyStore.Entry e = ks.getEntry(ALIAS, null);
            if (e instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) e).getSecretKey();
        }
        if (Build.VERSION.SDK_INT < 23) throw new IllegalStateException("API 23+");
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS);
        kg.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return kg.generateKey();
    }

    public static String encryptString(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        try {
            Cipher c = Cipher.getInstance(XFORM);
            c.init(Cipher.ENCRYPT_MODE, getKey());
            byte[] iv = c.getIV(), ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[1 + iv.length + ct.length];
            out[0] = (byte) iv.length;
            System.arraycopy(iv, 0, out, 1, iv.length);
            System.arraycopy(ct, 0, out, 1 + iv.length, ct.length);
            return PREFIX + Base64.encodeToString(out, Base64.NO_WRAP);
        } catch (Throwable t) { return null; }
    }

    public static String decryptString(String stored) {
        if (stored == null || stored.isEmpty()) return "";
        if (!stored.startsWith(PREFIX)) return stored;
        try {
            byte[] p = Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP);
            if (p.length < 29) return "";
            int ivLen = p[0] & 0xFF;
            if (ivLen < 12 || ivLen > 16 || p.length <= 1 + ivLen + 16) return "";
            byte[] iv = new byte[ivLen], ct = new byte[p.length - 1 - ivLen];
            System.arraycopy(p, 1, iv, 0, ivLen);
            System.arraycopy(p, 1 + ivLen, ct, 0, ct.length);
            Cipher c = Cipher.getInstance(XFORM);
            c.init(Cipher.DECRYPT_MODE, getKey(), new GCMParameterSpec(128, iv));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Throwable t) { return ""; }
    }

    public static void putSecretString(Context ctx, String pref, String key, String val) {
        if (ctx == null || pref == null || key == null) return;
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(pref, Context.MODE_PRIVATE);
        if (val == null || val.isEmpty()) { sp.edit().remove(key).apply(); return; }
        String enc = encryptString(val);
        if (enc != null) sp.edit().putString(key, enc).apply();
    }

    public static String getSecretString(Context ctx, String pref, String key) {
        if (ctx == null || pref == null || key == null) return "";
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(pref, Context.MODE_PRIVATE);
            String raw = sp.getString(key, "");
            if (raw == null || raw.isEmpty()) return "";
            if (raw.startsWith(PREFIX)) return decryptString(raw);
            String enc = encryptString(raw);
            if (enc != null) sp.edit().putString(key, enc).apply();
            return raw;
        } catch (Throwable t) { return ""; }
    }

    public static void writeSecretFile(Context ctx, String name, String val) {
        if (ctx == null || name == null || name.isEmpty()) return;
        try {
            File f = new File(ctx.getApplicationContext().getFilesDir(), name);
            if (val == null || val.isEmpty()) { if (f.exists()) f.delete(); return; }
            String enc = encryptString(val);
            if (enc == null) return;
            try (FileOutputStream fos = new FileOutputStream(f, false)) {
                fos.write(enc.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
        } catch (Throwable ignored) {}
    }

    public static String readSecretFile(Context ctx, String name) {
        if (ctx == null || name == null || name.isEmpty()) return "";
        try {
            File f = new File(ctx.getApplicationContext().getFilesDir(), name);
            if (!f.exists() || f.length() < 4) return "";
            int maxLen = (int) Math.min(f.length(), 65536L), n = 0;
            byte[] buf = new byte[maxLen];
            try (FileInputStream fis = new FileInputStream(f)) {
                while (n < maxLen) { int r = fis.read(buf, n, maxLen - n); if (r <= 0) break; n += r; }
            }
            if (n <= 0) return "";
            String raw = new String(buf, 0, n, StandardCharsets.UTF_8).trim();
            if (raw.isEmpty()) return "";
            if (raw.startsWith(PREFIX)) return decryptString(raw);
            writeSecretFile(ctx, name, raw);
            return raw;
        } catch (Throwable t) { return ""; }
    }
}
