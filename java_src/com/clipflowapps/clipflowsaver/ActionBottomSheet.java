package com.clipflowapps.clipflowsaver;

import android.app.*;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.lang.ref.WeakReference;

public class ActionBottomSheet {
    public interface OnPickListener { void onPick(int index); }
    private static WeakReference<Dialog> sActive = new WeakReference<>(null);

    private static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    private static Drawable pill(Context c, int bg, int brd, int rip, float rDp) {
        GradientDrawable gd = new GradientDrawable(); gd.setColor(bg); gd.setCornerRadius(dp(c, rDp));
        if (brd != 0) gd.setStroke(Math.max(1, dp(c, 1f)), brd);
        if (Build.VERSION.SDK_INT >= 21 && rip != 0) {
            GradientDrawable mk = new GradientDrawable(); mk.setColor(Color.WHITE); mk.setCornerRadius(dp(c, rDp));
            return new RippleDrawable(ColorStateList.valueOf(rip), gd, mk);
        }
        return gd;
    }

    public static void show(final Activity act, final String title, final String subtitle,
            final String[] labels, final String[] tags, final int[] colors, final OnPickListener listener) {
        if (act == null || act.isFinishing() || labels == null || labels.length == 0) return;
        try { Dialog p = sActive.get(); if (p != null && p.isShowing()) p.dismiss(); } catch (Throwable ignored) {}

        final boolean light = ThemeSyncManager.isLight(act);
        final int pri = light ? 0xFF0F172A : 0xFFF8FAFC, sec = light ? 0xFF64748B : 0xFF94A3B8;
        final int rBg = light ? 0xFFF8FAFC : 0xFF182030, rBrd = light ? 0xFFE2E8F0 : 0xFF253147;
        final int ripN = light ? 0x180F172A : 0x26FFFFFF;

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE); dlg.setCancelable(true); dlg.setCanceledOnTouchOutside(true);
        sActive = new WeakReference<>(dlg);

        FrameLayout outer = new FrameLayout(act);
        outer.setBackgroundColor(Color.TRANSPARENT); ThemeSyncManager.applyBottomNavInsets(outer, dp(act, 12), dp(act, 16), dp(act, 12), dp(act, 14));

        final LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL); sheet.setPadding(dp(act, 16), dp(act, 10), dp(act, 16), dp(act, 16));
        sheet.setBackground(pill(act, light ? 0xFFFFFFFF : 0xFF121722, light ? 0xFFE2E8F0 : 0xFF253045, 0, 26f));
        if (Build.VERSION.SDK_INT >= 21) { sheet.setElevation(dp(act, 18)); sheet.setClipToOutline(true); }

        final boolean[] closing = new boolean[]{false};
        final Runnable dismissSmooth = () -> {
            if (closing[0]) return; closing[0] = true;
            try {
                sheet.animate().translationY(dp(act, 110)).alpha(0f).setDuration(145L).setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> { try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {} }).start();
            } catch (Throwable ignored) { try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored2) {} }
        };

        View handle = new View(act); handle.setBackground(pill(act, light ? 0xFFCBD5E1 : 0xFF39465E, 0, 0, 4f));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(act, 38), dp(act, 4.5f));
        hLp.gravity = Gravity.CENTER_HORIZONTAL; hLp.bottomMargin = dp(act, 12); sheet.addView(handle, hLp);

        TextView tvT = new TextView(act); tvT.setText(title != null ? title : "Options"); tvT.setTextColor(pri);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f); tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setMaxLines(2); tvT.setEllipsize(TextUtils.TruncateAt.END); sheet.addView(tvT);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvS = new TextView(act); tvS.setText(subtitle); tvS.setTextColor(sec);
            tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f); tvS.setSingleLine(true); tvS.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = dp(act, 2); sLp.bottomMargin = dp(act, 12); sheet.addView(tvS, sLp);
        } else {
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.bottomMargin = dp(act, 12); tvT.setLayoutParams(tLp);
        }

        ScrollView sv = new ScrollView(act); sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(act); list.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            int col = (colors != null && i < colors.length) ? colors[i] : ThemeSyncManager.getAccentColor(act);
            String tag = (tags != null && i < tags.length && tags[i] != null) ? tags[i] : "\u2022";
            boolean danger = (col == 0xFFDC2626 || col == 0xFFEF4444);

            LinearLayout row = new LinearLayout(act); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10));
            row.setBackground(pill(act, danger ? (light ? 0xFFFFF5F5 : 0xFF28151B) : rBg,
                danger ? (light ? 0xFFFECACA : 0xFF53222E) : rBrd, ripN, 14f));
            row.setClickable(true); row.setFocusable(true);

            TextView ic = new TextView(act); ic.setText(tag); ic.setTextColor(Color.WHITE);
            ic.setTextSize(TypedValue.COMPLEX_UNIT_SP, tag.length() <= 2 ? 13f : 10f);
            ic.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD)); ic.setGravity(Gravity.CENTER);
            ic.setBackground(pill(act, col, 0, 0, 10f));
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(act, 34), dp(act, 34)); icLp.rightMargin = dp(act, 12);
            row.addView(ic, icLp);

            TextView tvL = new TextView(act); tvL.setText(labels[i]);
            tvL.setTextColor(danger ? (light ? 0xFFB91C1C : 0xFFFCA5A5) : pri);
            tvL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.2f); tvL.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            tvL.setSingleLine(true); tvL.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tvL, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView ch = new TextView(act); ch.setText("\u203A"); ch.setTextColor(sec); ch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            row.addView(ch);

            row.setOnClickListener(v -> {
                try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
                if (listener != null) listener.onPick(idx);
            });
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(act, 7); list.addView(row, rLp);
        }

        sv.addView(list);
        int maxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.56f);
        sheet.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, labels.length > 6 ? maxH : ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView btnC = new TextView(act); btnC.setText("Close"); btnC.setTextColor(pri);
        btnC.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f); btnC.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btnC.setGravity(Gravity.CENTER); btnC.setBackground(pill(act, rBg, rBrd, ripN, 14f));
        btnC.setClickable(true); btnC.setFocusable(true); btnC.setOnClickListener(v -> dismissSmooth.run());
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 43));
        clLp.topMargin = dp(act, 5); sheet.addView(btnC, clLp);

        outer.addView(sheet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        dlg.setContentView(outer);

        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT)); ThemeSyncManager.syncDialogBars(win, act);
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            win.setGravity(Gravity.BOTTOM); win.setWindowAnimations(0);
            try {
                WindowManager.LayoutParams lp = win.getAttributes(); lp.dimAmount = light ? 0.36f : 0.60f;
                win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); win.setAttributes(lp);
            } catch (Throwable ignored) {}
        }

        sheet.setTranslationY(dp(act, 120)); sheet.setAlpha(0f); dlg.show();
        sheet.animate().translationY(0f).alpha(1f).setDuration(210L).setInterpolator(new DecelerateInterpolator(2.1f)).start();
    }
}
