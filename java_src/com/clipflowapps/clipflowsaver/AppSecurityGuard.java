package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Debug;

import java.security.MessageDigest;
import java.util.Locale;

public class AppSecurityGuard {
    private static final String EXPECTED_PKG = "com.clipflowapps.clipflowsaver";
    private static final String EXPECTED_CERT_SHA256 = "__CERT_SHA256_PLACEHOLDER__";

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : dig) {
                sb.append(String.format(Locale.US, "%02X", b));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean verifySignature(Context ctx) {
        if (EXPECTED_CERT_SHA256.startsWith("__") || EXPECTED_CERT_SHA256.length() != 64) {
            return true;
        }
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
            return true;
        }
    }

    public static boolean enforce(final Activity act) {
        if (act == null) return true;
        String reason = null;
        if (!EXPECTED_PKG.equals(act.getPackageName())) {
            reason = "App package clone ya modify kiya gaya hai.";
        } else if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) {
            reason = "Debugger detect hua hai. Security ke liye app band kiya ja raha hai.";
        } else if (!verifySignature(act.getApplicationContext())) {
            reason = "App signature invalid hai (tampered APK). Sirf official MyTube install karein.";
        }

        if (reason != null) {
            final String fReason = reason;
            act.runOnUiThread(() -> {
                try {
                    new AlertDialog.Builder(act)
                        .setTitle("Security Shield Alert")
                        .setMessage(fReason)
                        .setCancelable(false)
                        .setPositiveButton("Exit", (d, w) -> {
                            try { act.finishAffinity(); } catch (Throwable ignored) { act.finish(); }
                        })
                        .show();
                } catch (Throwable t) {
                    try { act.finish(); } catch (Throwable ignored) {}
                }
            });
            return false;
        }
        return true;
    }
}
