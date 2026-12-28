package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.hardware.fingerprint.FingerprintManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Window;
import android.view.WindowManager;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;

public class AppLockManager {
    public static final String PREF_NAME = "mytube_app_lock_prefs";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_ALLOW_CRED = "allow_device_cred";
    public static final String KEY_FLAG_SECURE = "flag_secure";
    public static final String KEY_TIMEOUT_SEC = "timeout_sec";

    public static final String KEY_LOCK_MODE = "lock_mode";
    public static final String KEY_PERSONAL_TYPE = "personal_type";
    public static final String KEY_PERSONAL_HASH = "personal_hash";
    public static final String KEY_PERSONAL_SALT = "personal_salt";
    public static final String KEY_FAIL_COUNT = "personal_fail_count";
    public static final String KEY_LOCKOUT_UNTIL = "personal_lockout_until";

    public static final int MODE_SYSTEM = 0;
    public static final int MODE_PERSONAL = 1;

    public static final int PERSONAL_NONE = 0;
    public static final int PERSONAL_PIN = 1;
    public static final int PERSONAL_PASSWORD = 2;
    public static final int PERSONAL_PATTERN = 3;

    public static final int BIO_READY = 0;
    public static final int BIO_NONE_ENROLLED = 1;
    public static final int BIO_NO_HW = 2;
    public static final int BIO_UNAVAILABLE = 3;

    public static final int REQ_DEVICE_CRED = 7041;
    private static final long UNLOCK_GRACE_MS = 5000L;
    private static final long BIO_PROMPT_GUARD_MS = 60000L;
    private static final int MAX_FAIL_ATTEMPTS = 5;
    private static final long LOCKOUT_DURATION_MS = 15000L;

    private static volatile boolean sCallbacksRegistered = false;
    private static volatile boolean sInitialLaunchDone = false;
    private static volatile boolean sLocked = false;
    private static volatile boolean sSessionUnlocked = false;
    private static volatile boolean sInConfigChange = false;
    private static volatile boolean sBackgrounded = false;
    private static volatile boolean sDeviceCredInFlight = false;
    private static volatile boolean sBioPromptInFlight = false;
    private static volatile long sBioPromptStartElapsed = 0L;
    private static final Set<Integer> sStartedIds = new HashSet<>();
    private static volatile long sLastBgElapsed = 0L;
    private static volatile long sJustUnlockedAtElapsed = 0L;
    private static volatile long sLastLaunchMs = 0L;
    private static final String RESUME_PREF = "mytube_resume_state_v280";
    private static final String KEY_LAST_SCREEN = "last_screen";
    private static volatile String sColdRestoreScreen = "";
    private static volatile boolean sColdRestoreLoaded = false;

    public static boolean isLockScreenShowing() {
        return sLockActivityStarted || isBioPromptActive() || sDeviceCredInFlight;
    }

    private static void captureColdRestoreOnStartup(Context ctx) {
        if (sColdRestoreLoaded || ctx == null) return;
        sColdRestoreLoaded = true;
        try {
            String saved = ctx.getApplicationContext()
                .getSharedPreferences(RESUME_PREF, Context.MODE_PRIVATE)
                .getString(KEY_LAST_SCREEN, "home");
            sColdRestoreScreen = (saved != null) ? saved.trim() : "home";
        } catch (Throwable ignored) {
            sColdRestoreScreen = "home";
        }
    }

    public static void saveLastScreen(Context ctx, String screenKey) {
        if (ctx == null) return;
        sColdRestoreLoaded = true;
        sColdRestoreScreen = "";
        String k = (screenKey != null && !screenKey.trim().isEmpty()) ? screenKey.trim() : "home";
        if ("browser".equals(k)) k = "home";
        try {
            ctx.getApplicationContext()
                .getSharedPreferences(RESUME_PREF, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_SCREEN, k)
                .apply();
        } catch (Throwable ignored) {}
    }

    public static String consumeColdRestoreScreen(Context ctx) {
        if (!sColdRestoreLoaded && ctx != null) captureColdRestoreOnStartup(ctx);
        String out = (sColdRestoreScreen != null) ? sColdRestoreScreen : "";
        sColdRestoreScreen = "";
        if ("home".equals(out) || "browser".equals(out)) return "";
        return out;
    }

    private static void trackActivityLastScreen(Activity activity) {
        if (activity == null || isShareProxy(activity) || isLockActivity(activity)) return;
        String cls = activity.getClass().getName();
        if (cls.endsWith(".BrowserSnifferActivity")) {
            saveLastScreen(activity, "home");
            return;
        }
        if (cls.endsWith(".YMusicOnlineActivity")) {
            boolean ytMode = false;
            try {
                if (activity instanceof YMusicOnlineActivity) {
                    ytMode = ((YMusicOnlineActivity) activity).isYouTubeHubMode();
                }
            } catch (Throwable ignored) {}
            saveLastScreen(activity, ytMode ? "youtube" : "ymusic");
            return;
        }
        if (cls.endsWith(".DownloadsLibraryActivity")) { saveLastScreen(activity, "downloads"); return; }
        if (cls.endsWith(".DeviceAudioLibraryActivity")) { saveLastScreen(activity, "audio_lib"); return; }
        if (cls.endsWith(".DeviceMediaLibrariesActivity")) {
            String mode = "video";
            try {
                Intent it = activity.getIntent();
                String m = (it != null) ? it.getStringExtra("lib_mode") : null;
                if (m != null && !m.trim().isEmpty()) mode = m.trim().toLowerCase();
            } catch (Throwable ignored) {}
            saveLastScreen(activity, "media_" + mode);
            return;
        }
        if (cls.endsWith(".StudioToolsActivity")) { saveLastScreen(activity, "studio"); return; }
        if (cls.endsWith(".WhatsAppStatusActivity")) { saveLastScreen(activity, "whatsapp"); return; }
        if (cls.endsWith(".PrivateLockerActivity")) { saveLastScreen(activity, "locker"); return; }
        if (cls.endsWith(".SecuritySettingsActivity")) { saveLastScreen(activity, "security"); return; }
        if (cls.contains("PythonActivity")) { saveLastScreen(activity, "home"); }
    }


    public interface AuthListener {
        void onSuccess();
        void onFailedAttempt();
        void onError(int code, String message);
        void onRequestLegacyDeviceCred();
    }

    private static boolean isBioPromptActive() {
        return sBioPromptInFlight
            && sBioPromptStartElapsed > 0L
            && (SystemClock.elapsedRealtime() - sBioPromptStartElapsed) < BIO_PROMPT_GUARD_MS;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context ctx) {
        return ctx != null && prefs(ctx).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
        sInitialLaunchDone = true;
        sLocked = false;
        sSessionUnlocked = true;
        sBackgrounded = false;
        sLastBgElapsed = 0L;
        sJustUnlockedAtElapsed = SystemClock.elapsedRealtime();
    }

    public static int getLockMode(Context ctx) {
        if (ctx == null) return MODE_SYSTEM;
        int m = prefs(ctx).getInt(KEY_LOCK_MODE, MODE_SYSTEM);
        return (m == MODE_PERSONAL) ? MODE_PERSONAL : MODE_SYSTEM;
    }

    public static void setLockMode(Context ctx, int mode) {
        if (ctx == null) return;
        int clean = (mode == MODE_PERSONAL) ? MODE_PERSONAL : MODE_SYSTEM;
        prefs(ctx).edit().putInt(KEY_LOCK_MODE, clean).apply();
    }

    public static int getPersonalType(Context ctx) {
        if (ctx == null) return PERSONAL_NONE;
        int t = prefs(ctx).getInt(KEY_PERSONAL_TYPE, PERSONAL_NONE);
        if (t == PERSONAL_PIN || t == PERSONAL_PASSWORD || t == PERSONAL_PATTERN) return t;
        return PERSONAL_NONE;
    }

    public static String getPersonalTypeLabel(int type) {
        if (type == PERSONAL_PIN) return "6-Digit PIN";
        if (type == PERSONAL_PASSWORD) return "Password";
        if (type == PERSONAL_PATTERN) return "Pattern";
        return "Set nahi hai";
    }

    public static boolean hasPersonalCredential(Context ctx) {
        if (ctx == null) return false;
        SharedPreferences sp = prefs(ctx);
        int t = getPersonalType(ctx);
        String h = sp.getString(KEY_PERSONAL_HASH, "");
        String s = sp.getString(KEY_PERSONAL_SALT, "");
        return t != PERSONAL_NONE && h != null && !h.isEmpty() && s != null && !s.isEmpty();
    }

    public static boolean isValidPersonalPin(String pin) {
        return pin != null && pin.matches("\\d{6}");
    }

    public static boolean isValidPersonalPassword(String pwd) {
        return pwd != null && pwd.length() >= 4 && pwd.length() <= 32;
    }

    public static boolean isValidPersonalPattern(String pat) {
        if (pat == null || pat.isEmpty()) return false;
        String[] parts = pat.split("-");
        if (parts.length < 4 || parts.length > 9) return false;
        boolean[] seen = new boolean[9];
        for (String part : parts) {
            try {
                int d = Integer.parseInt(part);
                if (d < 0 || d > 8 || seen[d]) return false;
                seen[d] = true;
            } catch (Throwable t) {
                return false;
            }
        }
        return true;
    }

    private static String bytesToHex(byte[] data) {
        final char[] hex = "0123456789abcdef".toCharArray();
        char[] out = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int v = data[i] & 0xFF;
            out[i * 2] = hex[v >>> 4];
            out[i * 2 + 1] = hex[v & 0x0F];
        }
        return new String(out);
    }

    private static final String PBKDF2_PREFIX = "PBKDF2$";
    private static final int ALM_PBKDF2_ITERS = 20000;

    private static byte[] almHexToBytes(String h) {
        if (h == null || (h.length() % 2) != 0) return new byte[0];
        byte[] out = new byte[h.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    private static byte[] almPbkdf2Sha256(String pw, byte[] salt, int iters, int dkLen) throws Exception {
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

    private static String hashSecretLegacy(String secret, String saltHex) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return bytesToHex(md.digest((saltHex + ":" + secret).getBytes("UTF-8")));
        } catch (Throwable t) {
            return "";
        }
    }

    private static String hashSecret(String secret, String saltHex) {
        try {
            byte[] dk = almPbkdf2Sha256(secret, almHexToBytes(saltHex), ALM_PBKDF2_ITERS, 32);
            String hex = bytesToHex(dk);
            java.util.Arrays.fill(dk, (byte) 0);
            return PBKDF2_PREFIX + ALM_PBKDF2_ITERS + "$" + hex;
        } catch (Throwable t) {
            return "";
        }
    }

    public static boolean setPersonalCredential(Context ctx, int type, String secret) {
        if (ctx == null || secret == null) return false;
        if (type == PERSONAL_PIN && !isValidPersonalPin(secret)) return false;
        if (type == PERSONAL_PASSWORD && !isValidPersonalPassword(secret)) return false;
        if (type == PERSONAL_PATTERN && !isValidPersonalPattern(secret)) return false;
        if (type != PERSONAL_PIN && type != PERSONAL_PASSWORD && type != PERSONAL_PATTERN) return false;

        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String saltHex = bytesToHex(salt);
        String hashHex = hashSecret(secret, saltHex);
        if (hashHex.isEmpty()) return false;

        prefs(ctx).edit()
            .putInt(KEY_PERSONAL_TYPE, type)
            .putString(KEY_PERSONAL_SALT, saltHex)
            .putString(KEY_PERSONAL_HASH, hashHex)
            .putInt(KEY_FAIL_COUNT, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply();
        return true;
    }

    public static int getLockoutRemainingSec(Context ctx) {
        if (ctx == null) return 0;
        long until = prefs(ctx).getLong(KEY_LOCKOUT_UNTIL, 0L);
        if (until <= 0L) return 0;
        long diff = until - System.currentTimeMillis();
        if (diff <= 0L) {
            prefs(ctx).edit().putLong(KEY_LOCKOUT_UNTIL, 0L).apply();
            return 0;
        }
        if (diff > 30000L) {
            prefs(ctx).edit().putLong(KEY_LOCKOUT_UNTIL, 0L).putInt(KEY_FAIL_COUNT, 0).apply();
            return 0;
        }
        return (int) ((diff + 999L) / 1000L);
    }

    public static boolean verifyPersonalCredential(Context ctx, String attempt) {
        long t0 = android.os.SystemClock.elapsedRealtime();
        if (ctx == null || attempt == null || attempt.isEmpty()) return false;
        if (getLockoutRemainingSec(ctx) > 0) return false;

        SharedPreferences sp = prefs(ctx);
        String saltHex = sp.getString(KEY_PERSONAL_SALT, "");
        String savedHash = sp.getString(KEY_PERSONAL_HASH, "");
        if (saltHex == null || saltHex.isEmpty() || savedHash == null || savedHash.isEmpty()) {
            return false;
        }

        boolean isV2 = savedHash.startsWith(PBKDF2_PREFIX);
        String candHash = "";
        if (isV2) {
            try {
                String[] parts = savedHash.split("\\$");
                if (parts.length == 3) {
                    int iters = Math.max(5000, Math.min(100000, Integer.parseInt(parts[1])));
                    byte[] dk = almPbkdf2Sha256(attempt, almHexToBytes(saltHex), iters, 32);
                    candHash = PBKDF2_PREFIX + iters + "$" + bytesToHex(dk);
                    java.util.Arrays.fill(dk, (byte) 0);
                }
            } catch (Throwable ignored) {}
        } else {
            candHash = hashSecretLegacy(attempt, saltHex);
        }

        boolean match = false;
        try {
            if (!candHash.isEmpty()) {
                match = MessageDigest.isEqual(candHash.getBytes("UTF-8"), savedHash.getBytes("UTF-8"));
            }
        } catch (Throwable ignored) {}

        MyTubeLogger.recordLatency(ctx, "applock_verify", android.os.SystemClock.elapsedRealtime() - t0);

        if (match) {
            SharedPreferences.Editor ed = sp.edit().putInt(KEY_FAIL_COUNT, 0).putLong(KEY_LOCKOUT_UNTIL, 0L);
            if (!isV2) {
                byte[] newSalt = new byte[16];
                new SecureRandom().nextBytes(newSalt);
                String newSaltHex = bytesToHex(newSalt);
                String newHash = hashSecret(attempt, newSaltHex);
                if (!newHash.isEmpty()) {
                    ed.putString(KEY_PERSONAL_SALT, newSaltHex).putString(KEY_PERSONAL_HASH, newHash);
                }
            }
            ed.apply();
            return true;
        }

        int fails = sp.getInt(KEY_FAIL_COUNT, 0) + 1;
        if (fails >= MAX_FAIL_ATTEMPTS) {
            sp.edit().putInt(KEY_FAIL_COUNT, 0).putLong(KEY_LOCKOUT_UNTIL, System.currentTimeMillis() + LOCKOUT_DURATION_MS).apply();
            MyTubeLogger.logWarn(ctx, "applock", "lockout_triggered");
        } else {
            sp.edit().putInt(KEY_FAIL_COUNT, fails).apply();
        }
        return false;
    }

    public static boolean isAllowDeviceCred(Context ctx) {
        return ctx == null || prefs(ctx).getBoolean(KEY_ALLOW_CRED, true);
    }

    public static void setAllowDeviceCred(Context ctx, boolean allow) {
        if (ctx != null) prefs(ctx).edit().putBoolean(KEY_ALLOW_CRED, allow).apply();
    }

    public static boolean isFlagSecure(Context ctx) {
        return ctx != null && prefs(ctx).getBoolean(KEY_FLAG_SECURE, false);
    }

    public static void setFlagSecure(Context ctx, boolean secure) {
        if (ctx != null) prefs(ctx).edit().putBoolean(KEY_FLAG_SECURE, secure).apply();
    }

    public static int getTimeoutSeconds(Context ctx) {
        return ctx != null ? prefs(ctx).getInt(KEY_TIMEOUT_SEC, 60) : 60;
    }

    public static void setTimeoutSeconds(Context ctx, int sec) {
        if (ctx != null) prefs(ctx).edit().putInt(KEY_TIMEOUT_SEC, sec).apply();
    }

    public static String getTimeoutLabel(int sec) {
        if (sec == 0) return "Immediately";
        if (sec == 30) return "After 30 seconds";
        if (sec == 60) return "After 1 minute";
        if (sec == 300) return "After 5 minutes";
        return "Only on fresh open";
    }

    public static boolean isLocked() {
        return sLocked;
    }

    public static void setDeviceCredInFlight(boolean inFlight) {
        sDeviceCredInFlight = inFlight;
    }

    public static boolean isDeviceCredInFlight() {
        return sDeviceCredInFlight;
    }

    public static void markUnlocked() {
        sLocked = false;
        sSessionUnlocked = true;
        sBackgrounded = false;
        sInConfigChange = false;
        sDeviceCredInFlight = false;
        sBioPromptInFlight = false;
        sBioPromptStartElapsed = 0L;
        sLastBgElapsed = 0L;
        sJustUnlockedAtElapsed = SystemClock.elapsedRealtime();
    }

    public static void applySecureWindowFlag(Activity act) {
        if (act == null) return;
        try {
            Window w = act.getWindow();
            if (w == null) return;
            if (isFlagSecure(act)) {
                w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Throwable ignored) {}
    }

    public static boolean isDeviceSecure(Context ctx) {
        if (ctx == null) return false;
        try {
            KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isDeviceSecure();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasFingerprintHardware(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasFaceHardware(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getPackageManager().hasSystemFeature("android.hardware.biometrics.face");
        } catch (Throwable t) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    public static int getBiometricStatus(Context ctx) {
        if (ctx == null) return BIO_UNAVAILABLE;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                BiometricManager bm = (BiometricManager) ctx.getSystemService(BiometricManager.class);
                if (bm == null) return BIO_UNAVAILABLE;
                int res;
                if (Build.VERSION.SDK_INT >= 30) {
                    res = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK);
                } else {
                    res = bm.canAuthenticate();
                }
                if (res == BiometricManager.BIOMETRIC_SUCCESS) return BIO_READY;
                if (res == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) return BIO_NONE_ENROLLED;
                if (res == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) return BIO_NO_HW;
                return BIO_UNAVAILABLE;
            } else {
                FingerprintManager fm = (FingerprintManager) ctx.getSystemService(Context.FINGERPRINT_SERVICE);
                if (fm == null || !fm.isHardwareDetected()) return BIO_NO_HW;
                if (!fm.hasEnrolledFingerprints()) return BIO_NONE_ENROLLED;
                return BIO_READY;
            }
        } catch (Throwable t) {
            return BIO_UNAVAILABLE;
        }
    }

    public static boolean canAuthenticateSystem(Context ctx) {
        if (ctx == null) return false;
        return getBiometricStatus(ctx) == BIO_READY || isDeviceSecure(ctx);
    }

    public static boolean canAuthenticatePersonal(Context ctx) {
        return hasPersonalCredential(ctx);
    }

    public static boolean canAuthenticateAny(Context ctx) {
        if (ctx == null) return false;
        if (getLockMode(ctx) == MODE_PERSONAL) {
            return canAuthenticatePersonal(ctx);
        }
        return canAuthenticateSystem(ctx);
    }

    public static boolean isSilentColdShare(Activity act) {
        if (act == null) return false;
        try {
            if (!act.getClass().getName().endsWith(".PythonActivity")) return false;
            if (sSessionUnlocked) return false;
            Intent it = act.getIntent();
            if (it == null) return false;
            if ((it.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false;
            return it.getBooleanExtra("mytube_silent_cold", false)
                || it.hasExtra("mytube_share_nonce");
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isShareProxy(Activity act) {
        return act == null || act.getClass().getName().endsWith(".ShareProxyActivity");
    }

    private static boolean isLockActivity(Activity act) {
        return act != null && act.getClass().getName().endsWith(".AppLockActivity");
    }

    private static volatile boolean sLockActivityStarted = false;
    private static final long UNLOCK_HANDOFF_MS = 1800L;

    public static void setLockActivityStarted(boolean active) {
        sLockActivityStarted = active;
    }

    public static boolean isLockActivityStarted() {
        return sLockActivityStarted;
    }

    public static boolean isBioPromptRunning() {
        return isBioPromptActive();
    }

    private static void markAppBackgrounded(Context ctx, boolean fromSystemSignal) {
        if (ctx == null || sInConfigChange || sDeviceCredInFlight || isBioPromptActive()) return;
        long now = SystemClock.elapsedRealtime();
        if (!fromSystemSignal && sJustUnlockedAtElapsed > 0L && (now - sJustUnlockedAtElapsed) < UNLOCK_HANDOFF_MS) {
            return;
        }
        synchronized (sStartedIds) {
            sStartedIds.clear();
        }
        sBackgrounded = true;
        if (sLastBgElapsed == 0L) sLastBgElapsed = now;
        int tSec = getTimeoutSeconds(ctx);
        boolean outsideGrace = (tSec == 0 && (fromSystemSignal || sJustUnlockedAtElapsed == 0L || (now - sJustUnlockedAtElapsed) >= UNLOCK_HANDOFF_MS))
            || (sJustUnlockedAtElapsed == 0L)
            || (now - sJustUnlockedAtElapsed > UNLOCK_GRACE_MS);
        if (outsideGrace && isEnabled(ctx) && tSec == 0 && canAuthenticateAny(ctx)) {
            sLocked = true;
        }
    }

    private static void checkForegroundLock(Activity activity) {
        if (activity == null || isShareProxy(activity) || isLockActivity(activity)) return;
        if (sLockActivityStarted || isBioPromptActive() || sDeviceCredInFlight) return;
        if (isSilentColdShare(activity)) return;
        if (!sInitialLaunchDone) {
            sInitialLaunchDone = true;
            if (isEnabled(activity) && canAuthenticateAny(activity)) {
                sLocked = true;
            }
        }
        int timeoutSec = getTimeoutSeconds(activity);
        if (timeoutSec < 0 && sSessionUnlocked) {
            sBackgrounded = false;
            sLastBgElapsed = 0L;
            return;
        }

        boolean returningFromBg = (sBackgrounded && !sInConfigChange);
        sInConfigChange = false;
        sBackgrounded = false;
        long bgAt = sLastBgElapsed;
        sLastBgElapsed = 0L;

        long now = SystemClock.elapsedRealtime();
        boolean pastUnlockHandoff = (sJustUnlockedAtElapsed == 0L)
            || (now - sJustUnlockedAtElapsed >= UNLOCK_HANDOFF_MS);
        boolean outsideGrace = (timeoutSec == 0 && pastUnlockHandoff)
            || (sJustUnlockedAtElapsed == 0L)
            || (now - sJustUnlockedAtElapsed > UNLOCK_GRACE_MS);

        if (returningFromBg && outsideGrace && !sDeviceCredInFlight && !isBioPromptActive()
            && isEnabled(activity) && !isSilentColdShare(activity)) {
            if (timeoutSec == 0) {
                if (canAuthenticateAny(activity)) {
                    sLocked = true;
                }
            } else if (timeoutSec > 0 && bgAt > 0L) {
                long elapsed = now - bgAt;
                if (elapsed >= timeoutSec * 1000L && canAuthenticateAny(activity)) {
                    sLocked = true;
                }
            }
        }

        if (sLocked && isEnabled(activity) && !isSilentColdShare(activity) && canAuthenticateAny(activity)) {
            launchLockScreen(activity);
        }
    }

    public static void registerCallbacksIfNeeded(Activity act) {
        if (act == null) return;
        boolean wasReg = sCallbacksRegistered;
        initForApplication(act.getApplication());
        if (!wasReg && !isShareProxy(act) && !act.isFinishing()) {
            synchronized (sStartedIds) {
                sStartedIds.add(System.identityHashCode(act));
            }
            sBackgrounded = false;
        }
    }

    public static void initForApplication(final Application app) {
        if (app == null || sCallbacksRegistered) return;
        sCallbacksRegistered = true;
        captureColdRestoreOnStartup(app);

        try {
            app.registerComponentCallbacks(new android.content.ComponentCallbacks2() {
                @Override
                public void onTrimMemory(int level) {
                    if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                        markAppBackgrounded(app, true);
                    }
                }
                @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {}
                @Override public void onLowMemory() {}
            });
        } catch (Throwable ignored) {}

        try {
            android.content.IntentFilter sf = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
            android.content.BroadcastReceiver srx = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent it) {
                    if (it != null && Intent.ACTION_SCREEN_OFF.equals(it.getAction())) {
                        markAppBackgrounded(app, true);
                    }
                }
            };
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(srx, sf, Context.RECEIVER_NOT_EXPORTED);
            } else {
                app.registerReceiver(srx, sf);
            }
        } catch (Throwable ignored) {}

        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                if (!isShareProxy(activity) && !isLockActivity(activity)) {
                    applySecureWindowFlag(activity);
                }
            }

            @Override
            public void onActivityStarted(Activity activity) {
                if (isShareProxy(activity)) return;
                if (!isLockActivity(activity)) {
                    applySecureWindowFlag(activity);
                }
                synchronized (sStartedIds) {
                    sStartedIds.add(System.identityHashCode(activity));
                }
                if (isLockActivity(activity)) {
                    sLockActivityStarted = true;
                    sInConfigChange = false;
                    sBackgrounded = false;
                    sLastBgElapsed = 0L;
                    return;
                }
                checkForegroundLock(activity);
            }

            @Override
            public void onActivityResumed(Activity activity) {
                if (isShareProxy(activity)) return;
                if (isLockActivity(activity)) {
                    sLockActivityStarted = true;
                    return;
                }
                trackActivityLastScreen(activity);
                applySecureWindowFlag(activity);
                synchronized (sStartedIds) {
                    sStartedIds.add(System.identityHashCode(activity));
                }
                checkForegroundLock(activity);
            }

            @Override
            public void onActivityPaused(Activity activity) {}

            @Override
            public void onActivityStopped(Activity activity) {
                if (isShareProxy(activity)) return;
                boolean wasLock = isLockActivity(activity);
                if (wasLock && !isBioPromptActive() && !sDeviceCredInFlight) {
                    sLockActivityStarted = false;
                }
                boolean allStopped;
                synchronized (sStartedIds) {
                    sStartedIds.remove(System.identityHashCode(activity));
                    allStopped = sStartedIds.isEmpty();
                }
                if (activity.isChangingConfigurations()) {
                    sInConfigChange = true;
                    return;
                }
                if (wasLock) {
                    return;
                }
                if (allStopped) {
                    markAppBackgrounded(activity, false);
                }
            }

            @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
            @Override public void onActivityDestroyed(Activity activity) {
                if (activity != null) {
                    if (isLockActivity(activity)) {
                        sLockActivityStarted = false;
                    }
                    synchronized (sStartedIds) {
                        sStartedIds.remove(System.identityHashCode(activity));
                    }
                }
            }
        });
    }

    public static void onMainAppStart(Activity act) {
        if (act == null) return;
        registerCallbacksIfNeeded(act);
        applySecureWindowFlag(act);
        if (isSilentColdShare(act)) {
            return;
        }
        if (getTimeoutSeconds(act) < 0 && sSessionUnlocked) {
            return;
        }
        if (!sInitialLaunchDone) {
            sInitialLaunchDone = true;
            if (isEnabled(act) && canAuthenticateAny(act)) {
                sLocked = true;
                launchLockScreen(act);
            }
        } else if (sLocked && isEnabled(act) && canAuthenticateAny(act)) {
            launchLockScreen(act);
        }
    }

    public static void ensureLockedIfNeeded(Activity act) {
        if (act == null) return;
        registerCallbacksIfNeeded(act);
        applySecureWindowFlag(act);
        if (isSilentColdShare(act)) {
            return;
        }
        if (getTimeoutSeconds(act) < 0 && sSessionUnlocked) {
            return;
        }
        if (!sInitialLaunchDone) {
            sInitialLaunchDone = true;
            if (isEnabled(act) && canAuthenticateAny(act)) {
                sLocked = true;
            }
        }
        if (sLocked && isEnabled(act) && canAuthenticateAny(act)) {
            launchLockScreen(act);
        }
    }

    public static void launchLockScreen(Activity act) {
        if (act == null || act.isFinishing() || isShareProxy(act) || isLockActivity(act)) return;
        if (SplashInitProvider.isBlockingLock(act)) return;
        if (sLockActivityStarted || isBioPromptActive() || sDeviceCredInFlight) return;
        long now = SystemClock.elapsedRealtime();
        if (sJustUnlockedAtElapsed > 0L && (now - sJustUnlockedAtElapsed) < UNLOCK_HANDOFF_MS && !sLocked) return;
        if (now - sLastLaunchMs < 1500L) return;
        sLastLaunchMs = now;
        try {
            Intent it = new Intent(act, AppLockActivity.class);
            it.addFlags(
                Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                | Intent.FLAG_ACTIVITY_NO_ANIMATION
            );
            act.startActivity(it);
            act.overridePendingTransition(0, 0);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    public static boolean launchDeviceCredential(Activity act, String title, String subtitle) {
        if (act == null) return false;
        try {
            KeyguardManager km = (KeyguardManager) act.getSystemService(Context.KEYGUARD_SERVICE);
            if (km == null || !km.isDeviceSecure()) return false;
            Intent it = km.createConfirmDeviceCredentialIntent(
                title != null ? title : "MyTube Security",
                subtitle != null ? subtitle : "Phone PIN, Pattern ya Password daalein"
            );
            if (it != null) {
                sDeviceCredInFlight = true;
                act.startActivityForResult(it, REQ_DEVICE_CRED);
                return true;
            }
        } catch (Throwable ignored) {
            sDeviceCredInFlight = false;
        }
        return false;
    }

    public static CancellationSignal authenticate(
        final Activity act,
        final String title,
        final String subtitle,
        final String negativeLabel,
        final boolean allowDeviceCred,
        final AuthListener listener
    ) {
        if (act == null || listener == null) return null;
        final boolean bioReady = (getBiometricStatus(act) == BIO_READY);
        final boolean credReady = isDeviceSecure(act);

        if (Build.VERSION.SDK_INT >= 28 && (bioReady || (Build.VERSION.SDK_INT >= 30 && allowDeviceCred && credReady))) {
            try {
                final Handler mainH = new Handler(Looper.getMainLooper());
                Executor exec = new Executor() {
                    @Override
                    public void execute(Runnable command) {
                        mainH.post(command);
                    }
                };
                BiometricPrompt.Builder b = new BiometricPrompt.Builder(act)
                    .setTitle(title != null ? title : "Unlock MyTube")
                    .setSubtitle(subtitle != null ? subtitle : "Fingerprint ya Phone Lock se verify karein");

                boolean useSystemCred = false;
                if (Build.VERSION.SDK_INT >= 30) {
                    int mask = BiometricManager.Authenticators.BIOMETRIC_WEAK;
                    if (allowDeviceCred && credReady) {
                        mask |= BiometricManager.Authenticators.DEVICE_CREDENTIAL;
                        useSystemCred = true;
                    }
                    b.setAllowedAuthenticators(mask);
                    b.setConfirmationRequired(false);
                } else if (Build.VERSION.SDK_INT == 29) {
                    b.setConfirmationRequired(false);
                    if (allowDeviceCred && credReady) {
                        b.setDeviceCredentialAllowed(true);
                        useSystemCred = true;
                    }
                }

                if (!useSystemCred) {
                    final boolean legacyCredBtn = (allowDeviceCred && credReady);
                    b.setNegativeButton(
                        legacyCredBtn ? "Phone PIN" : (negativeLabel != null ? negativeLabel : "Cancel"),
                        exec,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                sBioPromptInFlight = false;
                                sBioPromptStartElapsed = 0L;
                                if (legacyCredBtn) {
                                    listener.onRequestLegacyDeviceCred();
                                } else {
                                    listener.onError(13, "Cancelled");
                                }
                            }
                        }
                    );
                }

                CancellationSignal sig = new CancellationSignal();
                sBioPromptStartElapsed = SystemClock.elapsedRealtime();
                sBioPromptInFlight = true;
                b.build().authenticate(sig, exec, new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        sBioPromptInFlight = false;
                        sBioPromptStartElapsed = 0L;
                        listener.onSuccess();
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        listener.onFailedAttempt();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        sBioPromptInFlight = false;
                        sBioPromptStartElapsed = 0L;
                        String msg = (errString != null && errString.length() > 0)
                            ? errString.toString() : "Verification cancel ho gaya";
                        listener.onError(errorCode, msg);
                    }
                });
                return sig;
            } catch (Throwable t) {
                sBioPromptInFlight = false;
                sBioPromptStartElapsed = 0L;
                if (allowDeviceCred && credReady) {
                    listener.onRequestLegacyDeviceCred();
                    return null;
                }
                listener.onError(-1, "Biometric prompt start nahi ho paya");
                return null;
            }
        }

        if (credReady) {
            listener.onRequestLegacyDeviceCred();
            return null;
        }
        listener.onError(-2, "Phone mein Fingerprint ya Screen Lock set nahi hai.");
        return null;
    }

    public static void openBiometricSettings(Activity act) {
        if (act == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                Intent it = new Intent(Settings.ACTION_BIOMETRIC_ENROLL);
                it.putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
                );
                act.startActivity(it);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            act.startActivity(new Intent("android.settings.FINGERPRINT_ENROLL"));
            return;
        } catch (Throwable ignored) {}
        try {
            act.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            return;
        } catch (Throwable ignored) {}
        try {
            act.startActivity(new Intent(Settings.ACTION_SETTINGS));
        } catch (Throwable ignored) {}
    }
}
