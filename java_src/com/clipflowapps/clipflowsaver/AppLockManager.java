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

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;

public class AppLockManager {
    public static final String PREF_NAME = "mytube_app_lock_prefs";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_ALLOW_CRED = "allow_device_cred";
    public static final String KEY_FLAG_SECURE = "flag_secure";
    public static final String KEY_TIMEOUT_SEC = "timeout_sec";

    public static final int BIO_READY = 0;
    public static final int BIO_NONE_ENROLLED = 1;
    public static final int BIO_NO_HW = 2;
    public static final int BIO_UNAVAILABLE = 3;

    public static final int REQ_DEVICE_CRED = 7041;
    private static final long UNLOCK_GRACE_MS = 5000L;
    private static final long BIO_PROMPT_GUARD_MS = 60000L;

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

    public static boolean canAuthenticateAny(Context ctx) {
        if (ctx == null) return false;
        return getBiometricStatus(ctx) == BIO_READY || isDeviceSecure(ctx);
    }

    public static boolean isSilentColdShare(Activity act) {
        if (act == null) return false;
        try {
            Intent it = act.getIntent();
            if (it == null) return false;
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

    public static void registerCallbacksIfNeeded(Activity act) {
        if (act == null || sCallbacksRegistered) return;
        Application app = act.getApplication();
        if (app == null) return;
        sCallbacksRegistered = true;
        if (!isShareProxy(act)) {
            synchronized (sStartedIds) {
                sStartedIds.add(System.identityHashCode(act));
            }
            sBackgrounded = false;
        }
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

                boolean returningFromBg = (sBackgrounded && !sInConfigChange);
                sInConfigChange = false;
                sBackgrounded = false;
                synchronized (sStartedIds) {
                    sStartedIds.add(System.identityHashCode(activity));
                }

                if (isLockActivity(activity)) return;

                int timeoutSec = getTimeoutSeconds(activity);
                if (timeoutSec < 0 && sSessionUnlocked) {
                    return;
                }

                long now = SystemClock.elapsedRealtime();
                boolean outsideGrace = (sJustUnlockedAtElapsed == 0L)
                    || (now - sJustUnlockedAtElapsed > UNLOCK_GRACE_MS);

                if (returningFromBg && outsideGrace && !sDeviceCredInFlight && !isBioPromptActive()
                    && isEnabled(activity) && !isSilentColdShare(activity)) {
                    if (timeoutSec == 0) {
                        if (canAuthenticateAny(activity)) {
                            sLocked = true;
                        }
                    } else if (timeoutSec > 0 && sLastBgElapsed > 0L) {
                        long elapsed = now - sLastBgElapsed;
                        if (elapsed >= timeoutSec * 1000L && canAuthenticateAny(activity)) {
                            sLocked = true;
                        }
                    }
                }

                if (sLocked && isEnabled(activity) && !isSilentColdShare(activity) && canAuthenticateAny(activity)) {
                    launchLockScreen(activity);
                }
            }

            @Override
            public void onActivityResumed(Activity activity) {
                if (!isShareProxy(activity) && !isLockActivity(activity)) {
                    applySecureWindowFlag(activity);
                }
            }

            @Override
            public void onActivityPaused(Activity activity) {}

            @Override
            public void onActivityStopped(Activity activity) {
                if (isShareProxy(activity)) return;
                boolean allStopped;
                synchronized (sStartedIds) {
                    sStartedIds.remove(System.identityHashCode(activity));
                    allStopped = sStartedIds.isEmpty();
                }
                if (activity.isChangingConfigurations()) {
                    sInConfigChange = true;
                    return;
                }
                if (allStopped) {
                    long now = SystemClock.elapsedRealtime();
                    sBackgrounded = true;
                    sLastBgElapsed = now;
                    boolean outsideGrace = (sJustUnlockedAtElapsed == 0L)
                        || (now - sJustUnlockedAtElapsed > UNLOCK_GRACE_MS);
                    if (outsideGrace && !sDeviceCredInFlight && !isBioPromptActive()
                        && isEnabled(activity) && getTimeoutSeconds(activity) == 0
                        && canAuthenticateAny(activity)) {
                        sLocked = true;
                    }
                }
            }

            @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
            @Override public void onActivityDestroyed(Activity activity) {
                if (activity != null) {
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
        long now = SystemClock.elapsedRealtime();
        if (now - sLastLaunchMs < 800L) return;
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
