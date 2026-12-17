package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Debug;
import android.os.Process;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

public class AppSecurityGuard {
    private static final String EXPECTED_PKG = "com.clipflowapps.clipflowsaver";
    private static final String EXPECTED_CERT_SHA256 = "__CERT_SHA256_PLACEHOLDER__";
    private static final String PREF_SEC = "mt_sec_guard_v2";
    private static volatile boolean sWatchdogStarted = false;

    private static boolean isReleaseLocked() {
        return EXPECTED_CERT_SHA256 != null
            && !EXPECTED_CERT_SHA256.startsWith("__")
            && EXPECTED_CERT_SHA256.length() == 64;
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(data);
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) {
                sb.append(String.format(Locale.US, "%02X", b));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String sha256Str(String s) {
        try {
            return sha256Hex((s == null ? "" : s).getBytes("UTF-8"));
        } catch (Throwable t) {
            return "";
        }
    }

    private static String getApkStamp(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            String src = (ctx.getApplicationInfo() != null && ctx.getApplicationInfo().sourceDir != null)
                ? ctx.getApplicationInfo().sourceDir : "";
            return sha256Str(src + "|" + (pi != null ? pi.lastUpdateTime : 0L));
        } catch (Throwable t) {
            return "unknown";
        }
    }

    private static boolean verifySignature(Context ctx) {
        if (!isReleaseLocked()) return true;
        try {
            PackageManager pm = ctx.getPackageManager();
            Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo si = pi != null ? pi.signingInfo : null;
                if (si != null) {
                    sigs = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
                }
            } else {
                @SuppressWarnings("deprecation")
                PackageInfo pi = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNATURES);
                if (pi != null) sigs = pi.signatures;
            }
            if (sigs == null || sigs.length == 0) return false;
            for (Signature s : sigs) {
                if (s != null && EXPECTED_CERT_SHA256.equalsIgnoreCase(sha256Hex(s.toByteArray()))) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean verifyApkCertDirect(Context ctx) {
        if (!isReleaseLocked()) return true;
        JarFile jf = null;
        try {
            ApplicationInfo ai = ctx.getApplicationInfo();
            if (ai == null || ai.sourceDir == null || ai.sourceDir.isEmpty()) return false;
            jf = new JarFile(ai.sourceDir, true);
            JarEntry je = jf.getJarEntry("AndroidManifest.xml");
            if (je == null) return false;
            byte[] buf = new byte[8192];
            InputStream is = jf.getInputStream(je);
            try {
                while (is.read(buf) != -1) {
                    // Drain entry so JarFile verifies digest and loads certificates
                }
            } finally {
                try { is.close(); } catch (Throwable ignored) {}
            }
            Certificate[] certs = je.getCertificates();
            if (certs == null || certs.length == 0) return false;
            for (Certificate c : certs) {
                if (c != null && EXPECTED_CERT_SHA256.equalsIgnoreCase(sha256Hex(c.getEncoded()))) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        } finally {
            if (jf != null) {
                try { jf.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static boolean hasTracerPid() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/status"));
            String ln;
            while ((ln = br.readLine()) != null) {
                if (ln.startsWith("TracerPid:")) {
                    String val = ln.substring(10).trim();
                    return !"0".equals(val) && !val.isEmpty();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (br != null) {
                try { br.close(); } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    private static boolean hasSuspiciousHooks(Context ctx) {
        try {
            String appCls = ctx.getApplicationContext().getClass().getName().toLowerCase(Locale.US);
            String[] badCls = {
                "binmt", "pmshook", "signaturekiller", "npmanager", "cc.binmt", "arm.stub"
            };
            for (String bc : badCls) {
                if (appCls.contains(bc)) return true;
            }
        } catch (Throwable ignored) {}

        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/maps"));
            String ln;
            String[] badLibs = {
                "frida-agent", "frida-gadget", "libfrida",
                "xposedbridge", "liblspd.so", "libxposed_art",
                "libsubstrate.so", "libsandhook", "libpine.so",
                "libwhale.so", "libdobby.so"
            };
            while ((ln = br.readLine()) != null) {
                String low = ln.toLowerCase(Locale.US);
                for (String bl : badLibs) {
                    if (low.contains(bl)) return true;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (br != null) {
                try { br.close(); } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    private static String checkTamperReason(Context ctx) {
        if (ctx == null) return null;
        if (!EXPECTED_PKG.equals(ctx.getPackageName())) {
            return "PKG_TAMPER";
        }
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) {
            return "DEBUGGER_ACTIVE";
        }
        if (!isReleaseLocked()) {
            return null;
        }
        try {
            if ((ctx.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                return "DEBUGGABLE_FLAG";
            }
        } catch (Throwable t) {
            return "APPINFO_FAIL";
        }
        if (!verifySignature(ctx)) {
            return "PMS_CERT_MISMATCH";
        }
        if (!verifyApkCertDirect(ctx)) {
            return "APK_CERT_MISMATCH";
        }
        if (hasTracerPid()) {
            return "TRACER_ATTACHED";
        }
        if (hasSuspiciousHooks(ctx)) {
            return "HOOK_DETECTED";
        }
        // Check if this exact APK build was previously bricked after tamper
        try {
            String stamp = getApkStamp(ctx);
            SharedPreferences sp = ctx.getSharedPreferences(PREF_SEC, Context.MODE_PRIVATE);
            String brickedStamp = sp.getString("bricked_stamp", "");
            if (!brickedStamp.isEmpty()) {
                if (brickedStamp.equals(stamp)) {
                    return "PREV_TAMPER_BRICK";
                } else {
                    // Genuine official upgrade installed by developer: clear old brick flag
                    sp.edit().remove("bricked_stamp").apply();
                    File bf = new File(ctx.getFilesDir(), ".mt_sec_brick");
                    if (bf.exists()) bf.delete();
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void corruptFileBytes(File f, SecureRandom sr) {
        if (f == null || !f.isFile()) return;
        FileOutputStream fos = null;
        try {
            int n = (int) Math.min(Math.max(f.length(), 128L), 4096L);
            byte[] junk = new byte[n];
            sr.nextBytes(junk);
            fos = new FileOutputStream(f, false);
            fos.write(junk);
            fos.flush();
        } catch (Throwable ignored) {
        } finally {
            if (fos != null) {
                try { fos.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void corruptTreeSafe(File dir, SecureRandom sr, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 4) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            String nm = f.getName();
            if (".locker".equals(nm)) continue;
            if (f.isDirectory()) {
                corruptTreeSafe(f, sr, depth + 1);
            } else {
                corruptFileBytes(f, sr);
            }
        }
    }

    public static void corruptAndCrash(final Context rawCtx, final String reason) {
        try {
            Context ctx = (rawCtx != null) ? rawCtx.getApplicationContext() : null;
            if (ctx != null) {
                SecureRandom sr = new SecureRandom();
                String stamp = getApkStamp(ctx);
                try {
                    ctx.getSharedPreferences(PREF_SEC, Context.MODE_PRIVATE)
                        .edit()
                        .putString("bricked_stamp", stamp)
                        .putString("last_reason", reason != null ? reason : "TAMPER")
                        .commit();
                } catch (Throwable ignored) {}
                try {
                    File bf = new File(ctx.getFilesDir(), ".mt_sec_brick");
                    byte[] junk = new byte[512];
                    sr.nextBytes(junk);
                    FileOutputStream fos = new FileOutputStream(bf, false);
                    fos.write(junk);
                    fos.close();
                } catch (Throwable ignored) {}
                // Corrupt ONLY tampered app's own extracted runtime bytecode & session/cache (never Downloads or .locker)
                try {
                    File pyAppDir = new File(ctx.getFilesDir(), "app");
                    if (pyAppDir.isDirectory()) {
                        corruptTreeSafe(pyAppDir, sr, 0);
                    }
                } catch (Throwable ignored) {}
                try {
                    File ck = new File(ctx.getFilesDir(), "ig_session.ck");
                    if (ck.isFile()) {
                        corruptFileBytes(ck, sr);
                        ck.delete();
                    }
                } catch (Throwable ignored) {}
                try {
                    File cdir = ctx.getCacheDir();
                    if (cdir != null && cdir.isDirectory()) {
                        corruptTreeSafe(cdir, sr, 0);
                    }
                } catch (Throwable ignored) {}
                try {
                    ctx.getSharedPreferences("mytube_ig_auth", Context.MODE_PRIVATE).edit().clear().commit();
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}

        if (rawCtx instanceof Activity) {
            try { ((Activity) rawCtx).finishAffinity(); } catch (Throwable ignored) {}
        }
        try { Process.killProcess(Process.myPid()); } catch (Throwable ignored) {}
        try { Runtime.getRuntime().halt(137); } catch (Throwable ignored) {}
        throw new Error("FATAL_INTEGRITY_CORRUPTION");
    }

    public static boolean enforce(final Activity act) {
        if (act == null) return true;
        String reason = checkTamperReason(act.getApplicationContext());
        if (reason != null) {
            corruptAndCrash(act, reason);
            return false;
        }
        startWatchdog(act);
        return true;
    }

    public static String verifyAndSign(final Activity act, final String nonce) {
        if (act == null) return "";
        String reason = checkTamperReason(act.getApplicationContext());
        if (reason != null) {
            corruptAndCrash(act, reason);
            return "";
        }
        startWatchdog(act);
        if (!isReleaseLocked()) return "DEV_OK";
        return sha256Str((nonce == null ? "" : nonce) + ":" + EXPECTED_CERT_SHA256 + ":MT_OK");
    }

    public static void startWatchdog(final Activity act) {
        if (act == null || !isReleaseLocked() || sWatchdogStarted) return;
        sWatchdogStarted = true;
        final Context appCtx = act.getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    try {
                        Thread.sleep(12000L);
                    } catch (InterruptedException ie) {
                        return;
                    }
                    String r = checkTamperReason(appCtx);
                    if (r != null) {
                        corruptAndCrash(appCtx, "WD_" + r);
                        return;
                    }
                }
            }
        }, "mt-sec-wd");
        t.setDaemon(true);
        t.start();
    }
}
