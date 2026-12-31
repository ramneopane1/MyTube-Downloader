package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.Dialog;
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
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HomeSheetBridge {
    private static volatile int sLastPickedIndex = -1;
    private static WeakReference<Dialog> sActive = new WeakReference<>(null);
    private static final ExecutorService THUMB_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mt-sheet-thumb");
        t.setDaemon(true);
        return t;
    });

    public static int getLastPickedIndex() {
        return sLastPickedIndex;
    }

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

    private static Dialog createShell(
        final Activity act, final boolean light,
        final LinearLayout[] outSheet, final Runnable[] outDismiss, final boolean cancelable
    ) {
        try {
            Dialog prev = sActive.get();
            if (prev != null && prev.isShowing()) prev.dismiss();
        } catch (Throwable ignored) {}

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(cancelable);
        dlg.setCanceledOnTouchOutside(cancelable);
        sActive = new WeakReference<>(dlg);

        FrameLayout outer = new FrameLayout(act);
        outer.setBackgroundColor(Color.TRANSPARENT);
        outer.setPadding(dp(act, 12), dp(act, 16), dp(act, 12), dp(act, 14));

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
                sheet.animate().translationY(dp(act, 110)).alpha(0f).setDuration(140L)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> { try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {} })
                    .start();
            } catch (Throwable ignored) {
                try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored2) {}
            }
        };

        outer.addView(sheet, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ));
        dlg.setContentView(outer);

        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            win.setGravity(Gravity.BOTTOM);
            win.setWindowAnimations(0);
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

    private static void addHandleAndBadge(Context ctx, LinearLayout sheet, String badgeText, int badgeCol, int badgeBg, Runnable onClose) {
        boolean light = ThemeSyncManager.isLight(ctx);
        View handle = new View(ctx);
        handle.setBackground(pill(ctx, light ? 0xFFCBD5E1 : 0xFF39465E, 0, 0, 4f));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 4.5f));
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.bottomMargin = dp(ctx, 12);
        sheet.addView(handle, hLp);

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = dp(ctx, 10);

        TextView badge = new TextView(ctx);
        badge.setText(badgeText);
        badge.setTextColor(badgeCol);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5));
        badge.setBackground(pill(ctx, badgeBg, 0, 0, 11f));
        top.addView(badge);
        top.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));

        if (onClose != null) {
            TextView xBtn = new TextView(ctx);
            xBtn.setText("\u2715");
            xBtn.setTextColor(light ? 0xFF64748B : 0xFF94A3B8);
            xBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            xBtn.setGravity(Gravity.CENTER);
            xBtn.setBackground(pill(ctx, light ? 0xFFF1F5F9 : 0xFF1B2333, light ? 0xFFE2E8F0 : 0xFF28344A, light ? 0x180F172A : 0x26FFFFFF, 16f));
            xBtn.setClickable(true);
            xBtn.setFocusable(true);
            xBtn.setOnClickListener(v -> onClose.run());
            top.addView(xBtn, new LinearLayout.LayoutParams(dp(ctx, 32), dp(ctx, 32)));
        }
        sheet.addView(top, tLp);
    }

    private static Bitmap makeRoundedThumb(Bitmap src, int radiusPx) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        if (w <= 0 || h <= 0) return src;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF rf = new RectF(0, 0, w, h);
        cv.drawRoundRect(rf, radiusPx, radiusPx, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        cv.drawBitmap(src, 0, 0, p);
        return out;
    }

    public static void showQualitySheet(
        final Activity act,
        final String title,
        final String meta,
        final String thumbUrl,
        final String itemsJson,
        final View.OnClickListener onPickListener
    ) {
        if (act == null || act.isFinishing()) return;
        act.runOnUiThread(() -> {
            if (act.isFinishing()) return;
            try {
                final JSONArray arr = new JSONArray(itemsJson != null ? itemsJson : "[]");
                final boolean light = ThemeSyncManager.isLight(act);
                final LinearLayout[] sheetRef = new LinearLayout[1];
                final Runnable[] dismissRef = new Runnable[1];
                final Dialog dlg = createShell(act, light, sheetRef, dismissRef, true);
                final LinearLayout sheet = sheetRef[0];

                ShareOverlayUiHelper.styleCardAndHeader(
                    act, sheet,
                    (title != null && !title.trim().isEmpty()) ? title.trim() : "Quality Chuno",
                    (meta != null) ? meta : "",
                    false,
                    v -> dismissRef[0].run()
                );

                if (thumbUrl != null && thumbUrl.startsWith("https://")) {
                    final ImageView ivThumb = new ImageView(act);
                    ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    ivThumb.setVisibility(View.GONE);
                    LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 136));
                    thLp.bottomMargin = dp(act, 10);
                    sheet.addView(ivThumb, Math.min(2, sheet.getChildCount()), thLp);
                    THUMB_EXEC.execute(() -> {
                        HttpURLConnection c = null;
                        try {
                            c = (HttpURLConnection) new URL(thumbUrl).openConnection();
                            c.setConnectTimeout(3500);
                            c.setReadTimeout(4500);
                            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)");
                            if (c.getResponseCode() == 200) {
                                try (InputStream is = c.getInputStream()) {
                                    BitmapFactory.Options o = new BitmapFactory.Options();
                                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                                    Bitmap raw = BitmapFactory.decodeStream(is, null, o);
                                    if (raw != null) {
                                        final Bitmap rounded = makeRoundedThumb(raw, dp(act, 14));
                                        if (rounded != raw) raw.recycle();
                                        act.runOnUiThread(() -> {
                                            if (dlg.isShowing() && rounded != null && !rounded.isRecycled()) {
                                                ivThumb.setImageBitmap(rounded);
                                                ivThumb.setVisibility(View.VISIBLE);
                                            }
                                        });
                                    }
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
                        }
                    });
                }

                ScrollView sv = new ScrollView(act);
                sv.setVerticalScrollBarEnabled(false);
                LinearLayout list = new LinearLayout(act);
                list.setOrientation(LinearLayout.VERTICAL);
                String lastSec = "";
                for (int i = 0; i < arr.length(); i++) {
                    final int idx = i;
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String k = o.optString("k", "v").toLowerCase();
                    String lbl = o.optString("l", "Download");
                    String sec = ("v".equals(k) || "video".equals(k)) ? "VIDEO QUALITIES"
                        : (("photo".equals(k) || "batch".equals(k) || "image".equals(k) || "file".equals(k) || "pdf".equals(k)) ? "PHOTOS & FILES" : "AUDIO & MP3");
                    if (!sec.equals(lastSec)) {
                        lastSec = sec;
                        ShareOverlayUiHelper.addSectionLabel(act, list, sec);
                    }
                    ShareOverlayUiHelper.addQualityRow(act, list, k, lbl, v -> {
                        sLastPickedIndex = idx;
                        try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
                        if (onPickListener != null) onPickListener.onClick(v);
                    });
                }
                sv.addView(list);
                int maxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.48f);
                LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    arr.length() > 5 ? maxH : ViewGroup.LayoutParams.WRAP_CONTENT
                );
                svLp.bottomMargin = dp(act, 6);
                sheet.addView(sv, svLp);

                ShareOverlayUiHelper.addActionPill(act, sheet, "Band Karo", false, v -> dismissRef[0].run());

                sheet.setTranslationY(dp(act, 110));
                sheet.setAlpha(0f);
                dlg.show();
                sheet.animate().translationY(0f).alpha(1f).setDuration(205L)
                    .setInterpolator(new DecelerateInterpolator(2.1f)).start();
            } catch (Throwable ignored) {}
        });
    }

    public static void showClipboardSheet(
        final Activity act,
        final String platform,
        final String shortUrl,
        final View.OnClickListener onOpenDownload,
        final View.OnClickListener onDismiss
    ) {
        if (act == null || act.isFinishing()) return;
        act.runOnUiThread(() -> {
            if (act.isFinishing()) return;
            try {
                final boolean light = ThemeSyncManager.isLight(act);
                final int acc = ThemeSyncManager.getAccentColor(act);
                final int pri = light ? 0xFF0F172A : 0xFFF8FAFC;
                final int sec = light ? 0xFF475569 : 0xFF94A3B8;
                final int urlBg = light ? 0xFFF8FAFC : 0xFF182030;
                final int urlBrd = light ? 0xFFE2E8F0 : 0xFF253147;

                final LinearLayout[] sheetRef = new LinearLayout[1];
                final Runnable[] dismissRef = new Runnable[1];
                final Dialog dlg = createShell(act, light, sheetRef, dismissRef, true);
                final LinearLayout sheet = sheetRef[0];

                final Runnable doClose = () -> {
                    dismissRef[0].run();
                    if (onDismiss != null) onDismiss.onClick(sheet);
                };
                dlg.setOnCancelListener(d -> { if (onDismiss != null) onDismiss.onClick(sheet); });

                String plat = (platform != null && !platform.isEmpty()) ? platform : "Media";
                addHandleAndBadge(act, sheet, plat.toUpperCase() + " LINK DETECTED", acc, ThemeSyncManager.getAccentSoftBg(act), doClose);

                TextView tvT = new TextView(act);
                tvT.setText(plat + " Link Mila!");
                tvT.setTextColor(pri);
                tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
                tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                sheet.addView(tvT);

                TextView tvU = new TextView(act);
                tvU.setText(shortUrl != null ? shortUrl : "");
                tvU.setTextColor(sec);
                tvU.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
                tvU.setMaxLines(2);
                tvU.setEllipsize(TextUtils.TruncateAt.END);
                tvU.setPadding(dp(act, 13), dp(act, 11), dp(act, 13), dp(act, 11));
                tvU.setBackground(pill(act, urlBg, urlBrd, 0, 14f));
                LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                uLp.topMargin = dp(act, 10);
                uLp.bottomMargin = dp(act, 14);
                sheet.addView(tvU, uLp);

                ShareOverlayUiHelper.addActionPill(act, sheet, "Download Options Kholo", true, v -> {
                    try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
                    if (onOpenDownload != null) onOpenDownload.onClick(v);
                });
                ShareOverlayUiHelper.addActionPill(act, sheet, "Band Karo", false, v -> doClose.run());

                sheet.setTranslationY(dp(act, 110));
                sheet.setAlpha(0f);
                dlg.show();
                sheet.animate().translationY(0f).alpha(1f).setDuration(200L)
                    .setInterpolator(new DecelerateInterpolator(2.1f)).start();
            } catch (Throwable ignored) {}
        });
    }

    public static void showCompleteSheet(
        final Activity act,
        final String savedPath,
        final String playBtnText,
        final View.OnClickListener onPlay
    ) {
        if (act == null || act.isFinishing()) return;
        act.runOnUiThread(() -> {
            if (act.isFinishing()) return;
            try {
                final boolean light = ThemeSyncManager.isLight(act);
                final int pri = light ? 0xFF0F172A : 0xFFF8FAFC;
                final int sec = light ? 0xFF475569 : 0xFF94A3B8;
                final int boxBg = light ? 0xFFF0FDF4 : 0xFF11251E;
                final int boxBrd = light ? 0xFFBBF7D0 : 0xFF1D4F3C;
                final int okCol = 0xFF10B981;

                final LinearLayout[] sheetRef = new LinearLayout[1];
                final Runnable[] dismissRef = new Runnable[1];
                final Dialog dlg = createShell(act, light, sheetRef, dismissRef, true);
                final LinearLayout sheet = sheetRef[0];

                addHandleAndBadge(act, sheet, "DOWNLOAD COMPLETE", okCol, light ? 0xFFD1FAE5 : 0xFF17382B, dismissRef[0]);

                TextView tvT = new TextView(act);
                tvT.setText("File Safely Save Ho Gayi!");
                tvT.setTextColor(pri);
                tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
                tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                sheet.addView(tvT);

                TextView tvP = new TextView(act);
                tvP.setText("Saved: " + (savedPath != null ? savedPath : ""));
                tvP.setTextColor(sec);
                tvP.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
                tvP.setPadding(dp(act, 13), dp(act, 11), dp(act, 13), dp(act, 11));
                tvP.setBackground(pill(act, boxBg, boxBrd, 0, 14f));
                LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pLp.topMargin = dp(act, 10);
                pLp.bottomMargin = dp(act, 14);
                sheet.addView(tvP, pLp);

                if (playBtnText != null && !playBtnText.isEmpty() && onPlay != null) {
                    ShareOverlayUiHelper.addActionPill(act, sheet, playBtnText, true, v -> {
                        try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
                        onPlay.onClick(v);
                    });
                }
                ShareOverlayUiHelper.addActionPill(act, sheet, "Band Karo", false, v -> dismissRef[0].run());

                sheet.setTranslationY(dp(act, 110));
                sheet.setAlpha(0f);
                dlg.show();
                sheet.animate().translationY(0f).alpha(1f).setDuration(200L)
                    .setInterpolator(new DecelerateInterpolator(2.1f)).start();
            } catch (Throwable ignored) {}
        });
    }

    public static void showEqAndSleepSheet(final Activity act) {
        if (act == null || act.isFinishing()) return;
        act.runOnUiThread(() -> {
            if (act.isFinishing()) return;
            try {
                final boolean light = ThemeSyncManager.isLight(act);
                final int acc = ThemeSyncManager.getAccentColor(act);
                final int pri = light ? 0xFF0F172A : 0xFFF8FAFC;
                final int sec = light ? 0xFF64748B : 0xFF94A3B8;
                final int chipBg = light ? 0xFFF1F5F9 : 0xFF1B2333;
                final int chipBrd = light ? 0xFFE2E8F0 : 0xFF28344A;
                final int ripN = light ? 0x180F172A : 0x26FFFFFF;

                final LinearLayout[] sheetRef = new LinearLayout[1];
                final Runnable[] dismissRef = new Runnable[1];
                final Dialog dlg = createShell(act, light, sheetRef, dismissRef, true);
                final LinearLayout sheet = sheetRef[0];

                addHandleAndBadge(act, sheet, "AUDIO STUDIO CONTROLS", acc, ThemeSyncManager.getAccentSoftBg(act), dismissRef[0]);

                TextView tvT = new TextView(act);
                tvT.setText("Equalizer & Sleep Timer");
                tvT.setTextColor(pri);
                tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.8f);
                tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tLp.bottomMargin = dp(act, 12);
                sheet.addView(tvT, tLp);

                final String[] presets = new String[]{"Normal", "Bass Boost", "Raag / Classical", "Vocal", "Treble"};
                final int[] curPreset = new int[]{Math.max(0, Math.min(presets.length - 1, ProAudioPlayer.getEqPreset()))};
                final TextView tvEq = new TextView(act);
                tvEq.setText("Equalizer Preset: " + presets[curPreset[0]]);
                tvEq.setTextColor(sec); tvEq.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                tvEq.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                sheet.addView(tvEq);

                final TextView[] pChips = new TextView[presets.length];
                final Runnable stylePresetChips = () -> {
                    for (int i = 0; i < pChips.length; i++) {
                        boolean on = (i == curPreset[0]);
                        pChips[i].setTextColor(on ? Color.WHITE : pri);
                        pChips[i].setBackground(pill(act, on ? acc : chipBg, on ? 0 : chipBrd, ripN, 12f));
                    }
                };
                for (int r = 0; r < 2; r++) {
                    LinearLayout row = new LinearLayout(act); row.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 38));
                    rLp.topMargin = dp(act, 7);
                    int sIdx = (r == 0) ? 0 : 3, eIdx = (r == 0) ? 3 : 5;
                    for (int i = sIdx; i < eIdx; i++) {
                        final int pi = i;
                        TextView ch = new TextView(act);
                        ch.setText(presets[i]); ch.setGravity(Gravity.CENTER);
                        ch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                        ch.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                        ch.setSingleLine(true); ch.setEllipsize(TextUtils.TruncateAt.END);
                        ch.setClickable(true); ch.setFocusable(true);
                        ch.setOnClickListener(v -> {
                            curPreset[0] = pi;
                            ProAudioPlayer.setEqPreset(pi);
                            tvEq.setText("Equalizer Preset: " + presets[pi]);
                            stylePresetChips.run();
                        });
                        pChips[i] = ch;
                        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                        if (i > sIdx) cLp.leftMargin = dp(act, 6);
                        row.addView(ch, cLp);
                    }
                    sheet.addView(row, rLp);
                }
                stylePresetChips.run();

                int initBass = Math.max(0, Math.min(100, ProAudioPlayer.getBassBoostPercent()));
                final TextView tvBass = new TextView(act);
                tvBass.setText("Bass Boost: " + initBass + "%");
                tvBass.setTextColor(sec); tvBass.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                tvBass.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                LinearLayout.LayoutParams bLblLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bLblLp.topMargin = dp(act, 14);
                sheet.addView(tvBass, bLblLp);

                SeekBar sbBass = new SeekBar(act);
                sbBass.setMax(100);
                sbBass.setProgress(initBass);
                if (Build.VERSION.SDK_INT >= 21) {
                    sbBass.setProgressTintList(ColorStateList.valueOf(acc));
                    sbBass.setThumbTintList(ColorStateList.valueOf(acc));
                }
                sbBass.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                        int snapped = (p / 5) * 5;
                        tvBass.setText("Bass Boost: " + snapped + "%");
                        if (fromUser) ProAudioPlayer.setBassBoostPercent(snapped);
                    }
                    @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                    @Override public void onStopTrackingTouch(SeekBar seekBar) {}
                });
                sheet.addView(sbBass, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                int curSleep = Math.max(0, ProAudioPlayer.getSleepTimerRemainingMin());
                final TextView tvSleep = new TextView(act);
                tvSleep.setText(curSleep > 0 ? ("Sleep Timer: " + curSleep + " min bacha hai") : "Sleep Timer: Off");
                tvSleep.setTextColor(sec); tvSleep.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                tvSleep.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slLp.topMargin = dp(act, 10);
                sheet.addView(tvSleep, slLp);

                final int[] minsArr = new int[]{0, 15, 30, 45, 60};
                final String[] minLbls = new String[]{"Off", "15m", "30m", "45m", "60m"};
                final int[] activeMin = new int[]{curSleep == 0 ? 0 : -1};
                final TextView[] sChips = new TextView[minsArr.length];
                final Runnable styleSleepChips = () -> {
                    for (int i = 0; i < sChips.length; i++) {
                        boolean on = (minsArr[i] == activeMin[0]);
                        sChips[i].setTextColor(on ? Color.WHITE : pri);
                        sChips[i].setBackground(pill(act, on ? acc : chipBg, on ? 0 : chipBrd, ripN, 11f));
                    }
                };
                LinearLayout sRow = new LinearLayout(act); sRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 38));
                srLp.topMargin = dp(act, 7); srLp.bottomMargin = dp(act, 14);
                for (int i = 0; i < minsArr.length; i++) {
                    final int mv = minsArr[i];
                    TextView ch = new TextView(act);
                    ch.setText(minLbls[i]); ch.setGravity(Gravity.CENTER);
                    ch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                    ch.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    ch.setClickable(true); ch.setFocusable(true);
                    ch.setOnClickListener(v -> {
                        activeMin[0] = mv;
                        ProAudioPlayer.setSleepTimerMinutes(mv);
                        tvSleep.setText(mv > 0 ? ("Sleep Timer: " + mv + " min set") : "Sleep Timer: Off");
                        styleSleepChips.run();
                    });
                    sChips[i] = ch;
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    if (i > 0) cLp.leftMargin = dp(act, 6);
                    sRow.addView(ch, cLp);
                }
                styleSleepChips.run();
                sheet.addView(sRow, srLp);

                ShareOverlayUiHelper.addActionPill(act, sheet, "Done", true, v -> dismissRef[0].run());

                sheet.setTranslationY(dp(act, 110)); sheet.setAlpha(0f); dlg.show();
                sheet.animate().translationY(0f).alpha(1f).setDuration(200L)
                    .setInterpolator(new DecelerateInterpolator(2.1f)).start();
            } catch (Throwable ignored) {}
        });
    }
}
