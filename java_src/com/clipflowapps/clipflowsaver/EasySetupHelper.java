package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class EasySetupHelper {
    private static AlertDialog sDialog = null;
    private static boolean sWizardActive = false;
    private static boolean sDismissedSession = false;

    public static boolean isOverlayOk(Context ctx) {
        if (Build.VERSION.SDK_INT < 23) return true;
        try { return Settings.canDrawOverlays(ctx); } catch (Throwable t) { return true; }
    }

    public static void showIfNeeded(final Activity act) {
        if (act == null || act.isFinishing() || sDismissedSession) return;
        if (isOverlayOk(act)) return;
        act.runOnUiThread(() -> showDialogInternal(act));
    }

    public static void onResume(final Activity act) {
        if (act == null || act.isFinishing() || !sWizardActive) return;
        act.runOnUiThread(() -> {
            if (isOverlayOk(act)) {
                sWizardActive = false;
                dismissQuietly();
                Toast.makeText(act, "Popup permission ON ho gayi! App ready hai.", Toast.LENGTH_SHORT).show();
            } else {
                showDialogInternal(act);
            }
        });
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
        } catch (Throwable t) {
            openAppDetails(act);
        }
    }

    private static void openAppDetails(Activity act) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + act.getPackageName()));
            act.startActivity(i);
        } catch (Throwable ignored) {}
    }

    private static void showDialogInternal(final Activity act) {
        if (act.isFinishing() || isOverlayOk(act)) return;
        dismissQuietly();

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(dp(act, 18), dp(act, 18), dp(act, 18), dp(act, 14));

        TextView head = new TextView(act);
        head.setText("1-Time Popup Setup");
        head.setTextColor(Color.WHITE);
        head.setTextSize(18);
        head.setGravity(Gravity.CENTER);
        root.addView(head);

        TextView desc = new TextView(act);
        desc.setText("Share karte hi seedha popup kholne ke liye 'Display over other apps' ON kar dein:");
        desc.setTextColor(Color.parseColor("#B0BEC5"));
        desc.setTextSize(12);
        desc.setGravity(Gravity.CENTER);
        desc.setPadding(0, dp(act, 8), 0, dp(act, 14));
        root.addView(desc);

        Button allowBtn = new Button(act);
        allowBtn.setText("Popup Permission Chalu Karo");
        allowBtn.setAllCaps(false);
        allowBtn.setTextColor(Color.WHITE);
        GradientDrawable abg = new GradientDrawable();
        abg.setColor(Color.parseColor("#1976D2"));
        abg.setCornerRadius(dp(act, 8));
        allowBtn.setBackground(abg);
        allowBtn.setOnClickListener(v -> openOverlaySettings(act));
        root.addView(allowBtn, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Button appInfoBtn = new Button(act);
        appInfoBtn.setText("App Settings (Battery / Pause)");
        appInfoBtn.setAllCaps(false);
        appInfoBtn.setTextColor(Color.parseColor("#CFD8DC"));
        GradientDrawable ibg = new GradientDrawable();
        ibg.setColor(Color.parseColor("#1C2331"));
        ibg.setCornerRadius(dp(act, 8));
        appInfoBtn.setBackground(ibg);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ilp.setMargins(0, dp(act, 8), 0, 0);
        appInfoBtn.setOnClickListener(v -> openAppDetails(act));
        root.addView(appInfoBtn, ilp);

        Button later = new Button(act);
        later.setText("Baad Mein");
        later.setAllCaps(false);
        later.setTextColor(Color.parseColor("#9FB0C3"));
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(Color.parseColor("#263238"));
        lbg.setCornerRadius(dp(act, 8));
        later.setBackground(lbg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(act, 8), 0, 0);
        later.setOnClickListener(v -> {
            sWizardActive = false;
            sDismissedSession = true;
            dismissQuietly();
        });
        root.addView(later, lp);

        AlertDialog.Builder b = new AlertDialog.Builder(act);
        b.setView(root);
        b.setCancelable(true);
        sDialog = b.create();
        sDialog.setOnCancelListener(d -> {
            sWizardActive = false;
            sDismissedSession = true;
        });
        try { sDialog.show(); } catch (Throwable ignored) {}
    }
}
