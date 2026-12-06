package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;

public class EasySetupHelper {
    private static AlertDialog sDialog = null;
    private static boolean sWizardActive = false;
    private static boolean sDismissedSession = false;
    private static boolean sLifecycleHooked = false;
    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static Runnable sPendingResume = null;

    public static boolean isOverlayOk(Context ctx) {
        if (Build.VERSION.SDK_INT < 23) return true;
        try { return Settings.canDrawOverlays(ctx); } catch (Throwable t) { return true; }
    }

    public static boolean isBatteryOk(Context ctx) {
        if (Build.VERSION.SDK_INT < 23) return true;
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        } catch (Throwable t) { return true; }
    }

    public static boolean isUnusedPauseOff(Context ctx) {
        if (Build.VERSION.SDK_INT < 30) return true;
        try {
            Method m = PackageManager.class.getMethod("isAutoRevokeWhitelisted");
            Object res = m.invoke(ctx.getPackageManager());
            return Boolean.TRUE.equals(res);
        } catch (Throwable t) { return true; }
    }

    public static boolean isAllOk(Context ctx) {
        return isOverlayOk(ctx) && isBatteryOk(ctx) && isUnusedPauseOff(ctx);
    }

    private static void ensureLifecycleHook(Activity act) {
        if (sLifecycleHooked || act == null) return;
        try {
            Application app = act.getApplication();
            if (app == null) return;
            sLifecycleHooked = true;
            app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityCreated(Activity a, Bundle b) {}
                @Override public void onActivityStarted(Activity a) {}
                @Override
                public void onActivityResumed(Activity a) {
                    if (a == null || sDismissedSession || !sWizardActive) return;
                    if (!a.getClass().getName().endsWith("PythonActivity")) return;
                    scheduleResumeCheck(a);
                }
                @Override public void onActivityPaused(Activity a) {}
                @Override public void onActivityStopped(Activity a) {}
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                @Override public void onActivityDestroyed(Activity a) {}
            });
        } catch (Throwable ignored) {}
    }

    private static void scheduleResumeCheck(final Activity act) {
        if (act == null || act.isFinishing() || !sWizardActive || sDismissedSession) return;
        if (sPendingResume != null) {
            sHandler.removeCallbacks(sPendingResume);
        }
        sPendingResume = () -> {
            if (act.isFinishing() || !sWizardActive || sDismissedSession) return;
            if (isAllOk(act)) {
                sWizardActive = false;
                dismissQuietly();
                Toast.makeText(act, "Sab 3 settings complete ho gayi! App ready hai.", Toast.LENGTH_SHORT).show();
            } else {
                showDialogInternal(act);
            }
        };
        sHandler.postDelayed(sPendingResume, 380L);
    }

    public static void showIfNeeded(final Activity act) {
        if (act == null || act.isFinishing() || sDismissedSession) return;
        ensureLifecycleHook(act);
        if (isAllOk(act)) return;
        sWizardActive = true;
        act.runOnUiThread(() -> showDialogInternal(act));
    }

    public static void onResume(final Activity act) {
        if (act == null || act.isFinishing() || !sWizardActive || sDismissedSession) return;
        ensureLifecycleHook(act);
        scheduleResumeCheck(act);
    }

    private static void dismissQuietly() {
        try {
            if (sDialog != null && sDialog.isShowing()) sDialog.dismiss();
        } catch (Throwable ignored) {}
        sDialog = null;
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static void openOverlaySettings(Activity act) {
        sWizardActive = true;
        dismissQuietly();
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + act.getPackageName()));
            act.startActivity(i);
            Toast.makeText(act, "MyTube ke aage 'Allow display over other apps' ON karke Back aayein", Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            openAppDetails(act, "'Display over other apps' ON karke Back aayein");
        }
    }

    private static void openAppDetails(Activity act, String hintMsg) {
        sWizardActive = true;
        dismissQuietly();
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + act.getPackageName()));
            act.startActivity(i);
            if (hintMsg != null) {
                Toast.makeText(act, hintMsg, Toast.LENGTH_LONG).show();
            }
        } catch (Throwable ignored) {}
    }

    private static LinearLayout makeRow(Activity act, String title, String sub, boolean ok, String btnLabel, Runnable onTap) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(ok ? "#162A22" : "#1C2331"));
        bg.setCornerRadius(dp(act, 10));
        row.setBackground(bg);
        row.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.setMargins(0, 0, 0, dp(act, 10));
        row.setLayoutParams(rp);

        LinearLayout txtCol = new LinearLayout(act);
        txtCol.setOrientation(LinearLayout.VERTICAL);
        TextView tv1 = new TextView(act);
        tv1.setText(title);
        tv1.setTextColor(Color.WHITE);
        tv1.setTextSize(14);
        txtCol.addView(tv1);

        TextView tv2 = new TextView(act);
        tv2.setText(sub);
        tv2.setTextColor(Color.parseColor("#9FB0C3"));
        tv2.setTextSize(11);
        txtCol.addView(tv2);

        row.addView(txtCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button btn = new Button(act);
        btn.setAllCaps(false);
        btn.setTextSize(12);
        btn.setTextColor(Color.WHITE);
        GradientDrawable bbg = new GradientDrawable();
        bbg.setColor(Color.parseColor(ok ? "#2E7D32" : "#1976D2"));
        bbg.setCornerRadius(dp(act, 8));
        btn.setBackground(bbg);
        btn.setPadding(dp(act, 12), dp(act, 6), dp(act, 12), dp(act, 6));
        if (ok) {
            btn.setText("Done ✓");
            btn.setEnabled(false);
        } else {
            btn.setText(btnLabel);
            btn.setOnClickListener(v -> onTap.run());
        }
        row.addView(btn);
        return row;
    }

    private static void showDialogInternal(final Activity act) {
        if (act == null || act.isFinishing() || sDismissedSession) return;
        boolean ovOk = isOverlayOk(act);
        boolean batOk = isBatteryOk(act);
        boolean unOk = isUnusedPauseOff(act);
        if (ovOk && batOk && unOk) {
            sWizardActive = false;
            dismissQuietly();
            return;
        }
        dismissQuietly();

        int doneCount = (ovOk ? 1 : 0) + (batOk ? 1 : 0) + (unOk ? 1 : 0);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(dp(act, 18), dp(act, 18), dp(act, 18), dp(act, 14));

        TextView head = new TextView(act);
        head.setText("1-Time Easy Setup (" + doneCount + "/3)");
        head.setTextColor(Color.WHITE);
        head.setTextSize(18);
        head.setGravity(Gravity.CENTER);
        root.addView(head);

        TextView desc = new TextView(act);
        desc.setText("Ek-ek karke neeche tap karein, setting badal kar Back aayein — baaki options yahin milenge:");
        desc.setTextColor(Color.parseColor("#B0BEC5"));
        desc.setTextSize(12);
        desc.setGravity(Gravity.CENTER);
        desc.setPadding(0, dp(act, 6), 0, dp(act, 14));
        root.addView(desc);

        root.addView(makeRow(
            act,
            "1. Floating Popup (Overlay)",
            "Share karte hi seedha popup khulega",
            ovOk,
            "Chalu Karo",
            () -> openOverlaySettings(act)
        ));

        root.addView(makeRow(
            act,
            "2. Battery (No Restrictions)",
            "App Info -> Power/Battery -> No restrictions",
            batOk,
            "Set Karo",
            () -> openAppDetails(act, "Power / Battery par tap karke 'No restrictions' chunein, phir Back aayein")
        ));

        root.addView(makeRow(
            act,
            "3. Unused App Pause Band",
            "App Info -> 'Pause app activity if unused' OFF",
            unOk,
            "Band Karo",
            () -> openAppDetails(act, "'Pause app activity if unused' ko OFF karke Back aayein")
        ));

        Button later = new Button(act);
        later.setText("Baad Mein");
        later.setAllCaps(false);
        later.setTextColor(Color.parseColor("#CFD8DC"));
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(Color.parseColor("#263238"));
        lbg.setCornerRadius(dp(act, 8));
        later.setBackground(lbg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(act, 4), 0, 0);
        later.setOnClickListener(v -> {
            sWizardActive = false;
            sDismissedSession = true;
            dismissQuietly();
        });
        root.addView(later, lp);

        AlertDialog.Builder b = new AlertDialog.Builder(act);
        b.setView(root);
        b.setCancelable(false);
        sDialog = b.create();
        try { sDialog.show(); } catch (Throwable ignored) {}
    }
}
