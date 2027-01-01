package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.lang.ref.WeakReference;

public class ModernDialogSheet {
    public interface OnTextListener {
        void onSubmit(String text);
    }

    private static WeakReference<Dialog> sActive = new WeakReference<>(null);

    private static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()
        ));
    }

    private static Drawable pill(Context c, int bg, int brd, int rip, float rDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, rDp));
        if (brd != 0) gd.setStroke(Math.max(1, dp(c, 1f)), brd);
        if (Build.VERSION.SDK_INT >= 21 && rip != 0) {
            GradientDrawable mk = new GradientDrawable();
            mk.setColor(Color.WHITE);
            mk.setCornerRadius(dp(c, rDp));
            return new RippleDrawable(ColorStateList.valueOf(rip), gd, mk);
        }
        return gd;
    }

    private static Dialog createSheetShell(
        final Activity act, final boolean light,
        final LinearLayout[] outSheet, final Runnable[] outDismiss, final boolean withKeyboard
    ) {
        try {
            Dialog prev = sActive.get();
            if (prev != null && prev.isShowing()) prev.dismiss();
        } catch (Throwable ignored) {}

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(true);
        dlg.setCanceledOnTouchOutside(true);
        sActive = new WeakReference<>(dlg);

        FrameLayout outer = new FrameLayout(act);
        outer.setBackgroundColor(Color.TRANSPARENT);
        ThemeSyncManager.applyBottomNavInsets(outer, dp(act, 12), dp(act, 16), dp(act, 12), dp(act, 14));

        final LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(act, 18), dp(act, 10), dp(act, 18), dp(act, 18));
        sheet.setBackground(pill(
            act,
            light ? 0xFFFFFFFF : 0xFF121722,
            light ? 0xFFE2E8F0 : 0xFF253045,
            0, 26f
        ));
        if (Build.VERSION.SDK_INT >= 21) {
            sheet.setElevation(dp(act, 18));
            sheet.setClipToOutline(true);
        }

        final boolean[] closing = new boolean[]{false};
        final Runnable dismissSmooth = () -> {
            if (closing[0]) return;
            closing[0] = true;
            try {
                View focus = dlg.getCurrentFocus();
                if (focus != null) {
                    InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
                }
            } catch (Throwable ignored) {}
            try {
                sheet.animate().translationY(dp(act, 110)).alpha(0f).setDuration(140L)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> { try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {} })
                    .start();
            } catch (Throwable ignored) {
                try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored2) {}
            }
        };

        View handle = new View(act);
        handle.setBackground(pill(act, light ? 0xFFCBD5E1 : 0xFF39465E, 0, 0, 4f));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(act, 38), dp(act, 4.5f));
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.bottomMargin = dp(act, 14);
        sheet.addView(handle, hLp);

        outer.addView(sheet, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ));
        dlg.setContentView(outer);

        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ThemeSyncManager.syncDialogBars(win, act);
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            win.setGravity(Gravity.BOTTOM);
            win.setWindowAnimations(0);
            if (withKeyboard) {
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            }
            try {
                WindowManager.LayoutParams lp = win.getAttributes();
                lp.dimAmount = light ? 0.36f : 0.62f;
                win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                win.setAttributes(lp);
            } catch (Throwable ignored) {}
        }

        outSheet[0] = sheet;
        outDismiss[0] = dismissSmooth;
        return dlg;
    }

    private static TextView makeBtn(Context c, String label, int bg, int brd, int txtCol, int rip) {
        TextView b = new TextView(c);
        b.setText(label);
        b.setTextColor(txtCol);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setBackground(pill(c, bg, brd, rip, 14f));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnTouchListener((v, ev) -> {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(70L).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) v.animate().scaleX(1f).scaleY(1f).setDuration(105L).start();
            return false;
        });
        return b;
    }

    public static void showInput(
        final Activity act, final String title, final String subtitle,
        final String initialValue, final String hint, final String positiveLabel, final OnTextListener listener
    ) {
        if (act == null || act.isFinishing()) return;
        final boolean light = ThemeSyncManager.isLight(act);
        final int acc = ThemeSyncManager.getAccentColor(act);
        final int pri = light ? 0xFF0F172A : 0xFFF8FAFC;
        final int sec = light ? 0xFF64748B : 0xFF94A3B8;
        final int inBg = light ? 0xFFF8FAFC : 0xFF182030;
        final int inBrd = light ? 0xFFCBD5E1 : 0xFF2E3B52;
        final int secBtnBg = light ? 0xFFF1F5F9 : 0xFF1E2738;
        final int secBtnBrd = light ? 0xFFE2E8F0 : 0xFF2E3A50;
        final int ripN = light ? 0x180F172A : 0x26FFFFFF;

        final LinearLayout[] sheetRef = new LinearLayout[1];
        final Runnable[] dismissRef = new Runnable[1];
        final Dialog dlg = createSheetShell(act, light, sheetRef, dismissRef, true);
        final LinearLayout sheet = sheetRef[0];

        TextView tvT = new TextView(act);
        tvT.setText(title != null ? title : "Edit");
        tvT.setTextColor(pri);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        sheet.addView(tvT);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvS = new TextView(act);
            tvS.setText(subtitle);
            tvS.setTextColor(sec);
            tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            tvS.setSingleLine(true);
            tvS.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = dp(act, 3);
            sheet.addView(tvS, sLp);
        }

        final LinearLayout inputWrap = new LinearLayout(act);
        inputWrap.setOrientation(LinearLayout.HORIZONTAL);
        inputWrap.setGravity(Gravity.CENTER_VERTICAL);
        inputWrap.setPadding(dp(act, 14), dp(act, 4), dp(act, 10), dp(act, 4));
        GradientDrawable focusBg = new GradientDrawable();
        focusBg.setColor(inBg); focusBg.setCornerRadius(dp(act, 14)); focusBg.setStroke(dp(act, 1.6f), acc);
        GradientDrawable normalBg = new GradientDrawable();
        normalBg.setColor(inBg); normalBg.setCornerRadius(dp(act, 14)); normalBg.setStroke(dp(act, 1f), inBrd);
        inputWrap.setBackground(focusBg);

        final EditText et = new EditText(act);
        et.setBackground(null);
        et.setTextColor(pri);
        et.setHintTextColor(sec);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.2f);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        et.setPadding(0, dp(act, 10), 0, dp(act, 10));
        if (hint != null) et.setHint(hint);
        if (initialValue != null && !initialValue.isEmpty()) {
            et.setText(initialValue);
            try { et.setSelection(initialValue.length()); } catch (Throwable ignored) {}
        }
        et.setOnFocusChangeListener((v, hasFocus) -> inputWrap.setBackground(hasFocus ? focusBg : normalBg));
        inputWrap.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView clearBtn = new TextView(act);
        clearBtn.setText("\u2715");
        clearBtn.setTextColor(sec);
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setBackground(pill(act, secBtnBg, 0, ripN, 12f));
        clearBtn.setOnClickListener(v -> et.setText(""));
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(dp(act, 26), dp(act, 26));
        clrLp.leftMargin = dp(act, 6);
        inputWrap.addView(clearBtn, clrLp);

        LinearLayout.LayoutParams iwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        iwLp.topMargin = dp(act, 14); iwLp.bottomMargin = dp(act, 16);
        sheet.addView(inputWrap, iwLp);

        final Runnable doSubmit = () -> {
            String val = (et.getText() != null) ? et.getText().toString() : "";
            try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
            if (listener != null) listener.onSubmit(val);
        };
        et.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { doSubmit.run(); return true; }
            return false;
        });

        LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnCancel = makeBtn(act, "Cancel", secBtnBg, secBtnBrd, pri, ripN);
        btnCancel.setOnClickListener(v -> dismissRef[0].run());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(act, 45), 1f);
        cLp.rightMargin = dp(act, 8);
        btnRow.addView(btnCancel, cLp);

        TextView btnOk = makeBtn(act, positiveLabel != null ? positiveLabel : "Save", acc, 0, Color.WHITE, 0x33FFFFFF);
        btnOk.setOnClickListener(v -> doSubmit.run());
        btnRow.addView(btnOk, new LinearLayout.LayoutParams(0, dp(act, 45), 1.25f));
        sheet.addView(btnRow);

        sheet.setTranslationY(dp(act, 110)); sheet.setAlpha(0f); dlg.show();
        sheet.animate().translationY(0f).alpha(1f).setDuration(200L)
            .setInterpolator(new DecelerateInterpolator(2.1f)).start();
        et.postDelayed(() -> {
            try {
                et.requestFocus();
                InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT);
            } catch (Throwable ignored) {}
        }, 120L);
    }

    public static void showConfirm(
        final Activity act, final String title, final String message,
        final String positiveLabel, final boolean dangerPositive, final Runnable onPositive
    ) {
        showConfirm3(act, title, message, positiveLabel, dangerPositive, onPositive, null, false, null);
    }

    public static void showConfirm3(
        final Activity act, final String title, final String message,
        final String positiveLabel, final boolean dangerPositive, final Runnable onPositive,
        final String neutralLabel, final boolean dangerNeutral, final Runnable onNeutral
    ) {
        if (act == null || act.isFinishing()) return;
        final boolean light = ThemeSyncManager.isLight(act);
        final int acc = ThemeSyncManager.getAccentColor(act);
        final int pri = light ? 0xFF0F172A : 0xFFF8FAFC;
        final int sec = light ? 0xFF475569 : 0xFF94A3B8;
        final int secBtnBg = light ? 0xFFF1F5F9 : 0xFF1E2738;
        final int secBtnBrd = light ? 0xFFE2E8F0 : 0xFF2E3A50;
        final int ripN = light ? 0x180F172A : 0x26FFFFFF;
        final int dangerCol = 0xFFDC2626;

        final LinearLayout[] sheetRef = new LinearLayout[1];
        final Runnable[] dismissRef = new Runnable[1];
        final Dialog dlg = createSheetShell(act, light, sheetRef, dismissRef, false);
        final LinearLayout sheet = sheetRef[0];

        TextView badge = new TextView(act);
        badge.setText(dangerPositive ? "PERMANENT ACTION" : "CONFIRM");
        badge.setTextColor(dangerPositive ? (light ? 0xFFB91C1C : 0xFFFCA5A5) : acc);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setPadding(dp(act, 10), dp(act, 4), dp(act, 10), dp(act, 4));
        badge.setBackground(pill(
            act,
            dangerPositive ? (light ? 0xFFFEE2E2 : 0xFF3A1820) : ThemeSyncManager.getAccentSoftBg(act),
            0, 0, 10f
        ));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = dp(act, 10);
        sheet.addView(badge, bLp);

        TextView tvT = new TextView(act);
        tvT.setText(title != null ? title : "Confirm");
        tvT.setTextColor(pri);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        sheet.addView(tvT);

        if (message != null && !message.isEmpty()) {
            TextView tvM = new TextView(act);
            tvM.setText(message);
            tvM.setTextColor(sec);
            tvM.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.4f);
            tvM.setLineSpacing(dp(act, 3), 1f);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.topMargin = dp(act, 8); mLp.bottomMargin = dp(act, 16);
            sheet.addView(tvM, mLp);
        } else {
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.bottomMargin = dp(act, 16);
            tvT.setLayoutParams(tLp);
        }

        if (neutralLabel != null && !neutralLabel.isEmpty()) {
            TextView btnPos = makeBtn(act, positiveLabel != null ? positiveLabel : "OK", dangerPositive ? dangerCol : acc, 0, Color.WHITE, 0x33FFFFFF);
            btnPos.setOnClickListener(v -> {
                try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
                if (onPositive != null) onPositive.run();
            });
            LinearLayout.LayoutParams p1Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 45));
            p1Lp.bottomMargin = dp(act, 8);
            sheet.addView(btnPos, p1Lp);

            int nBg = dangerNeutral ? (light ? 0xFFFFF1F2 : 0xFF2D161D) : secBtnBg;
            int nBrd = dangerNeutral ? (light ? 0xFFFECDD3 : 0xFF5A2232) : secBtnBrd;
            int nTxt = dangerNeutral ? (light ? 0xFFB91C1C : 0xFFFCA5A5) : pri;
            TextView btnNeu = makeBtn(act, neutralLabel, nBg, nBrd, nTxt, ripN);
            btnNeu.setOnClickListener(v -> {
                try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
                if (onNeutral != null) onNeutral.run();
            });
            LinearLayout.LayoutParams p2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 44));
            p2Lp.bottomMargin = dp(act, 8);
            sheet.addView(btnNeu, p2Lp);

            TextView btnCan = makeBtn(act, "Cancel", secBtnBg, secBtnBrd, pri, ripN);
            btnCan.setOnClickListener(v -> dismissRef[0].run());
            sheet.addView(btnCan, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 43)));
        } else {
            LinearLayout btnRow = new LinearLayout(act);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            TextView btnCancel = makeBtn(act, "Cancel", secBtnBg, secBtnBrd, pri, ripN);
            btnCancel.setOnClickListener(v -> dismissRef[0].run());
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(act, 45), 1f);
            cLp.rightMargin = dp(act, 8);
            btnRow.addView(btnCancel, cLp);

            TextView btnOk = makeBtn(act, positiveLabel != null ? positiveLabel : "Confirm", dangerPositive ? dangerCol : acc, 0, Color.WHITE, 0x33FFFFFF);
            btnOk.setOnClickListener(v -> {
                try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
                if (onPositive != null) onPositive.run();
            });
            btnRow.addView(btnOk, new LinearLayout.LayoutParams(0, dp(act, 45), 1.25f));
            sheet.addView(btnRow);
        }

        sheet.setTranslationY(dp(act, 110)); sheet.setAlpha(0f); dlg.show();
        sheet.animate().translationY(0f).alpha(1f).setDuration(200L)
            .setInterpolator(new DecelerateInterpolator(2.1f)).start();
    }

    public interface OnDualTextListener {
        void onSubmit(String first, String second);
    }

    public static void showInfo(final Activity act, final String title, final String message, final String okLabel) {
        if (act == null || act.isFinishing()) return;
        final boolean light = ThemeSyncManager.isLight(act);
        final int acc = ThemeSyncManager.getAccentColor(act);
        final int pri = light ? 0xFF0F172A : 0xFFF8FAFC;
        final int sec = light ? 0xFF475569 : 0xFF94A3B8;
        final int boxBg = light ? 0xFFF8FAFC : 0xFF182030;
        final int boxBrd = light ? 0xFFE2E8F0 : 0xFF253147;

        final LinearLayout[] sheetRef = new LinearLayout[1];
        final Runnable[] dismissRef = new Runnable[1];
        final Dialog dlg = createSheetShell(act, light, sheetRef, dismissRef, false);
        final LinearLayout sheet = sheetRef[0];

        TextView badge = new TextView(act);
        badge.setText("INFO");
        badge.setTextColor(acc);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setPadding(dp(act, 10), dp(act, 4), dp(act, 10), dp(act, 4));
        badge.setBackground(pill(act, ThemeSyncManager.getAccentSoftBg(act), 0, 0, 10f));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = dp(act, 10);
        sheet.addView(badge, bLp);

        TextView tvT = new TextView(act);
        tvT.setText(title != null ? title : "Details");
        tvT.setTextColor(pri);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        sheet.addView(tvT);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        TextView tvM = new TextView(act);
        tvM.setText(message != null ? message : "");
        tvM.setTextColor(sec);
        tvM.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.4f);
        tvM.setLineSpacing(dp(act, 4), 1f);
        tvM.setPadding(dp(act, 14), dp(act, 12), dp(act, 14), dp(act, 12));
        tvM.setBackground(pill(act, boxBg, boxBrd, 0, 14f));
        tvM.setTextIsSelectable(true);
        sv.addView(tvM);
        int maxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.42f);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        svLp.topMargin = dp(act, 12); svLp.bottomMargin = dp(act, 16);
        if (message != null && message.length() > 260) svLp.height = maxH;
        sheet.addView(sv, svLp);

        TextView btnOk = makeBtn(act, okLabel != null ? okLabel : "OK", acc, 0, Color.WHITE, 0x33FFFFFF);
        btnOk.setOnClickListener(v -> dismissRef[0].run());
        sheet.addView(btnOk, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 45)));

        sheet.setTranslationY(dp(act, 110)); sheet.setAlpha(0f); dlg.show();
        sheet.animate().translationY(0f).alpha(1f).setDuration(200L).setInterpolator(new DecelerateInterpolator(2.1f)).start();
    }

    public static void showSecretInput(
        final Activity act, final String title, final String subtitle, final String hint,
        final boolean numericPin, final int maxLen, final String positiveLabel, final OnTextListener listener
    ) {
        if (act == null || act.isFinishing()) return;
        final boolean light = ThemeSyncManager.isLight(act);
        final int acc = ThemeSyncManager.getAccentColor(act);
        final int pri = light ? 0xFF0F172A : 0xFFF8FAFC;
        final int sec = light ? 0xFF64748B : 0xFF94A3B8;
        final int inBg = light ? 0xFFF8FAFC : 0xFF182030;
        final int inBrd = light ? 0xFFCBD5E1 : 0xFF2E3B52;
        final int secBtnBg = light ? 0xFFF1F5F9 : 0xFF1E2738;
        final int secBtnBrd = light ? 0xFFE2E8F0 : 0xFF2E3A50;
        final int ripN = light ? 0x180F172A : 0x26FFFFFF;

        final LinearLayout[] sheetRef = new LinearLayout[1];
        final Runnable[] dismissRef = new Runnable[1];
        final Dialog dlg = createSheetShell(act, light, sheetRef, dismissRef, true);
        final LinearLayout sheet = sheetRef[0];

        TextView tvT = new TextView(act);
        tvT.setText(title != null ? title : "Verify");
        tvT.setTextColor(pri); tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        sheet.addView(tvT);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvS = new TextView(act);
            tvS.setText(subtitle); tvS.setTextColor(sec); tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = dp(act, 3); sheet.addView(tvS, sLp);
        }

        final LinearLayout inputWrap = new LinearLayout(act);
        inputWrap.setOrientation(LinearLayout.HORIZONTAL); inputWrap.setGravity(Gravity.CENTER_VERTICAL);
        inputWrap.setPadding(dp(act, 14), dp(act, 4), dp(act, 10), dp(act, 4));
        GradientDrawable focusBg = new GradientDrawable(); focusBg.setColor(inBg); focusBg.setCornerRadius(dp(act, 14)); focusBg.setStroke(dp(act, 1.6f), acc);
        GradientDrawable normalBg = new GradientDrawable(); normalBg.setColor(inBg); normalBg.setCornerRadius(dp(act, 14)); normalBg.setStroke(dp(act, 1f), inBrd);
        inputWrap.setBackground(focusBg);

        final int maskedType = numericPin
            ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD)
            : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final int plainType = numericPin
            ? InputType.TYPE_CLASS_NUMBER
            : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        final boolean[] shown = new boolean[]{false};

        final EditText et = new EditText(act);
        et.setBackground(null); et.setTextColor(pri); et.setHintTextColor(sec);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f); et.setSingleLine(true);
        et.setInputType(maskedType); et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        et.setPadding(0, dp(act, 10), 0, dp(act, 10));
        if (hint != null) et.setHint(hint);
        if (maxLen > 0) et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(maxLen)});
        et.setOnFocusChangeListener((v, hasFocus) -> inputWrap.setBackground(hasFocus ? focusBg : normalBg));
        inputWrap.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView eyeBtn = new TextView(act);
        eyeBtn.setText("Show"); eyeBtn.setTextColor(acc); eyeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        eyeBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        eyeBtn.setPadding(dp(act, 10), dp(act, 6), dp(act, 10), dp(act, 6));
        eyeBtn.setBackground(pill(act, secBtnBg, 0, ripN, 10f));
        eyeBtn.setOnClickListener(v -> {
            shown[0] = !shown[0];
            int pos = et.getSelectionEnd();
            et.setInputType(shown[0] ? plainType : maskedType);
            eyeBtn.setText(shown[0] ? "Hide" : "Show");
            try { if (pos >= 0) et.setSelection(pos); } catch (Throwable ignored) {}
        });
        inputWrap.addView(eyeBtn);

        LinearLayout.LayoutParams iwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        iwLp.topMargin = dp(act, 14); iwLp.bottomMargin = dp(act, 16);
        sheet.addView(inputWrap, iwLp);

        final Runnable doSubmit = () -> {
            String val = (et.getText() != null) ? et.getText().toString() : "";
            try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
            if (listener != null) listener.onSubmit(val);
        };
        et.setOnEditorActionListener((v, actionId, ev) -> { if (actionId == EditorInfo.IME_ACTION_DONE) { doSubmit.run(); return true; } return false; });

        LinearLayout btnRow = new LinearLayout(act); btnRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnCancel = makeBtn(act, "Cancel", secBtnBg, secBtnBrd, pri, ripN);
        btnCancel.setOnClickListener(v -> dismissRef[0].run());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(act, 45), 1f); cLp.rightMargin = dp(act, 8);
        btnRow.addView(btnCancel, cLp);
        TextView btnOk = makeBtn(act, positiveLabel != null ? positiveLabel : "Confirm", acc, 0, Color.WHITE, 0x33FFFFFF);
        btnOk.setOnClickListener(v -> doSubmit.run());
        btnRow.addView(btnOk, new LinearLayout.LayoutParams(0, dp(act, 45), 1.25f));
        sheet.addView(btnRow);

        sheet.setTranslationY(dp(act, 110)); sheet.setAlpha(0f); dlg.show();
        sheet.animate().translationY(0f).alpha(1f).setDuration(200L).setInterpolator(new DecelerateInterpolator(2.1f)).start();
        et.postDelayed(() -> {
            try { et.requestFocus(); InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE); if (imm != null) imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT); } catch (Throwable ignored) {}
        }, 120L);
    }

    public static void showDualPasswordInput(
        final Activity act, final String title, final String subtitle,
        final String hint1, final String hint2, final String positiveLabel, final OnDualTextListener listener
    ) {
        if (act == null || act.isFinishing()) return;
        final boolean light = ThemeSyncManager.isLight(act);
        final int acc = ThemeSyncManager.getAccentColor(act);
        final int pri = light ? 0xFF0F172A : 0xFFF8FAFC;
        final int sec = light ? 0xFF64748B : 0xFF94A3B8;
        final int inBg = light ? 0xFFF8FAFC : 0xFF182030;
        final int inBrd = light ? 0xFFCBD5E1 : 0xFF2E3B52;
        final int secBtnBg = light ? 0xFFF1F5F9 : 0xFF1E2738;
        final int secBtnBrd = light ? 0xFFE2E8F0 : 0xFF2E3A50;
        final int ripN = light ? 0x180F172A : 0x26FFFFFF;

        final LinearLayout[] sheetRef = new LinearLayout[1];
        final Runnable[] dismissRef = new Runnable[1];
        final Dialog dlg = createSheetShell(act, light, sheetRef, dismissRef, true);
        final LinearLayout sheet = sheetRef[0];

        TextView tvT = new TextView(act);
        tvT.setText(title != null ? title : "Set Password"); tvT.setTextColor(pri);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f); tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        sheet.addView(tvT);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvS = new TextView(act); tvS.setText(subtitle); tvS.setTextColor(sec); tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = dp(act, 3); sheet.addView(tvS, sLp);
        }

        final int masked = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        final EditText et1 = new EditText(act), et2 = new EditText(act);
        EditText[] ets = new EditText[]{et1, et2};
        String[] hints = new String[]{hint1, hint2};
        for (int i = 0; i < 2; i++) {
            EditText e = ets[i];
            e.setTextColor(pri); e.setHintTextColor(sec); e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            e.setSingleLine(true); e.setInputType(masked); e.setHint(hints[i]);
            e.setPadding(dp(act, 14), dp(act, 12), dp(act, 14), dp(act, 12));
            e.setBackground(pill(act, inBg, i == 0 ? acc : inBrd, 0, 14f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(act, i == 0 ? 14 : 10);
            if (i == 1) lp.bottomMargin = dp(act, 16);
            sheet.addView(e, lp);
        }

        final Runnable doSubmit = () -> {
            String p1 = et1.getText() != null ? et1.getText().toString() : "";
            String p2 = et2.getText() != null ? et2.getText().toString() : "";
            try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
            if (listener != null) listener.onSubmit(p1, p2);
        };
        et2.setImeOptions(EditorInfo.IME_ACTION_DONE);
        et2.setOnEditorActionListener((v, actionId, ev) -> { if (actionId == EditorInfo.IME_ACTION_DONE) { doSubmit.run(); return true; } return false; });

        LinearLayout btnRow = new LinearLayout(act); btnRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnCancel = makeBtn(act, "Cancel", secBtnBg, secBtnBrd, pri, ripN);
        btnCancel.setOnClickListener(v -> dismissRef[0].run());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(act, 45), 1f); cLp.rightMargin = dp(act, 8);
        btnRow.addView(btnCancel, cLp);
        TextView btnOk = makeBtn(act, positiveLabel != null ? positiveLabel : "Save", acc, 0, Color.WHITE, 0x33FFFFFF);
        btnOk.setOnClickListener(v -> doSubmit.run());
        btnRow.addView(btnOk, new LinearLayout.LayoutParams(0, dp(act, 45), 1.25f));
        sheet.addView(btnRow);

        sheet.setTranslationY(dp(act, 110)); sheet.setAlpha(0f); dlg.show();
        sheet.animate().translationY(0f).alpha(1f).setDuration(200L).setInterpolator(new DecelerateInterpolator(2.1f)).start();
        et1.postDelayed(() -> {
            try { et1.requestFocus(); InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE); if (imm != null) imm.showSoftInput(et1, InputMethodManager.SHOW_IMPLICIT); } catch (Throwable ignored) {}
        }, 120L);
    }
}
