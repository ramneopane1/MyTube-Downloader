package com.clipflowapps.clipflowsaver;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.Locale;

public class MediaLibrarySheet {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<Dialog> sActiveDlg = new WeakReference<>(null);

    public static void show(final Activity act) {
        if (act == null || act.isFinishing()) return;
        MAIN.post(() -> { if (!act.isFinishing()) showOnMain(act); });
    }

    private static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    private static Drawable makeGradCard(Context c, int c1, int c2, int stroke, int ripple, float rDp) {
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        gd.setCornerRadius(dp(c, rDp));
        gd.setStroke(Math.max(1, dp(c, 1f)), stroke);
        if (Build.VERSION.SDK_INT >= 21) {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(Color.WHITE); mask.setCornerRadius(dp(c, rDp));
            return new RippleDrawable(ColorStateList.valueOf(ripple), gd, mask);
        }
        return gd;
    }

    private static Drawable makePill(Context c, int bg, int stroke, int ripple, float rDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg); gd.setCornerRadius(dp(c, rDp));
        if (stroke != 0) gd.setStroke(Math.max(1, dp(c, 1f)), stroke);
        if (Build.VERSION.SDK_INT >= 21 && ripple != 0) {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(Color.WHITE); mask.setCornerRadius(dp(c, rDp));
            return new RippleDrawable(ColorStateList.valueOf(ripple), gd, mask);
        }
        return gd;
    }

    private static void showOnMain(final Activity act) {
        try { Dialog p = sActiveDlg.get(); if (p != null && p.isShowing()) p.dismiss(); } catch (Throwable ignored) {}

        final boolean light = ThemeSyncManager.isLight(act);
        final int accent = ThemeSyncManager.getAccentColor(act);
        final int sheetBg = light ? 0xFFFFFFFF : 0xFF121722;
        final int sheetStroke = light ? 0xFFE2E8F0 : 0xFF253045;
        final int handleCol = light ? 0xFFCBD5E1 : 0xFF39465E;
        final int txtPri = light ? 0xFF0F172A : 0xFFF8FAFC;
        final int txtSec = light ? 0xFF64748B : 0xFF94A3B8;
        final int pillBg = light ? 0xFFF1F5F9 : 0xFF1B2333;
        final int pillBrd = light ? 0xFFE2E8F0 : 0xFF28344A;
        final int rippleN = light ? 0x180F172A : 0x26FFFFFF;

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(true); dlg.setCanceledOnTouchOutside(true);
        sActiveDlg = new WeakReference<>(dlg);

        FrameLayout outer = new FrameLayout(act);
        outer.setBackgroundColor(Color.TRANSPARENT);
        outer.setPadding(dp(act, 12), dp(act, 16), dp(act, 12), dp(act, 14));

        final LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(act, 18), dp(act, 10), dp(act, 18), dp(act, 18));
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(sheetBg); sbg.setCornerRadius(dp(act, 28));
        sbg.setStroke(Math.max(1, dp(act, 1f)), sheetStroke);
        sheet.setBackground(sbg);
        if (Build.VERSION.SDK_INT >= 21) { sheet.setElevation(dp(act, 18)); sheet.setClipToOutline(true); }

        final boolean[] closing = new boolean[]{false};
        final Runnable dismissSmooth = () -> {
            if (closing[0]) return;
            closing[0] = true;
            try {
                sheet.animate().translationY(dp(act, 120)).alpha(0f).setDuration(155L)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> { try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {} })
                    .start();
            } catch (Throwable ignored) { try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored2) {} }
        };

        View handle = new View(act);
        handle.setBackground(makePill(act, handleCol, 0, 0, 4f));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(act, 40), dp(act, 4.5f));
        hLp.gravity = Gravity.CENTER_HORIZONTAL; hLp.bottomMargin = dp(act, 14);
        sheet.addView(handle, hLp);

        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = dp(act, 12);

        LinearLayout tCol = new LinearLayout(act); tCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvT = new TextView(act);
        tvT.setText("Media Library"); tvT.setTextColor(txtPri);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setSingleLine(true); tCol.addView(tvT);

        TextView tvS = new TextView(act);
        tvS.setText("Browse device audio, videos, photos & PDFs");
        tvS.setTextColor(txtSec); tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        tvS.setSingleLine(true); tvS.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dp(act, 2); tCol.addView(tvS, sLp);
        header.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout xBtn = new FrameLayout(act);
        xBtn.setBackground(makePill(act, pillBg, pillBrd, rippleN, 18f));
        xBtn.setClickable(true); xBtn.setFocusable(true);
        xBtn.addView(new VectorGlyphView(act, VectorGlyphView.ICON_CLOSE, txtSec),
            new FrameLayout.LayoutParams(dp(act, 15), dp(act, 15), Gravity.CENTER));
        xBtn.setOnClickListener(v -> dismissSmooth.run());
        LinearLayout.LayoutParams xLp = new LinearLayout.LayoutParams(dp(act, 34), dp(act, 34));
        xLp.leftMargin = dp(act, 10); header.addView(xBtn, xLp);
        sheet.addView(header, hdrLp);

        final int slop = ViewConfiguration.get(act).getScaledTouchSlop();
        header.setOnTouchListener(new View.OnTouchListener() {
            private float downY; private boolean drag;
            @Override public boolean onTouch(View v, MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) { downY = ev.getRawY(); drag = false; return true; }
                if (a == MotionEvent.ACTION_MOVE) {
                    float dy = ev.getRawY() - downY;
                    if (dy > slop) drag = true;
                    if (drag && dy > 0f) { sheet.setTranslationY(dy * 0.85f); sheet.setAlpha(Math.max(0.55f, 1f - dy / dp(act, 360))); }
                    return true;
                }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    float dy = ev.getRawY() - downY;
                    if (drag && dy > dp(act, 64)) dismissSmooth.run();
                    else if (drag) sheet.animate().translationY(0f).alpha(1f).setDuration(150L).start();
                    drag = false; return true;
                }
                return false;
            }
        });

        LinearLayout statRow = new LinearLayout(act);
        statRow.setOrientation(LinearLayout.HORIZONTAL); statRow.setGravity(Gravity.CENTER_VERTICAL);
        statRow.setPadding(dp(act, 12), dp(act, 7), dp(act, 12), dp(act, 7));
        statRow.setBackground(makePill(act, pillBg, pillBrd, 0, 12f));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.bottomMargin = dp(act, 14);
        View dot = new View(act);
        GradientDrawable ddr = new GradientDrawable(); ddr.setShape(GradientDrawable.OVAL); ddr.setColor(accent);
        dot.setBackground(ddr);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(act, 7), dp(act, 7));
        dLp.rightMargin = dp(act, 8); statRow.addView(dot, dLp);
        final TextView tvStat = new TextView(act);
        tvStat.setText("Device Media Hub  \u2022  Scanning storage...");
        tvStat.setTextColor(txtSec); tvStat.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        tvStat.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvStat.setSingleLine(true); tvStat.setEllipsize(TextUtils.TruncateAt.END);
        statRow.addView(tvStat, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(statRow, stLp);

        final TextView[] countViews = new TextView[4];
        LinearLayout row1 = new LinearLayout(act); row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1Lp.bottomMargin = dp(act, 11);
        LinearLayout.LayoutParams lLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lLp1.rightMargin = dp(act, 5.5f);
        LinearLayout.LayoutParams rLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); rLp1.leftMargin = dp(act, 5.5f);

        row1.addView(buildBentoCard(act, light, VectorGlyphView.ICON_AUDIO, "Audio", "Songs & recordings",
            0xFFF97316, 0xFFEA580C, light ? 0xFFFFF8F2 : 0xFF231914, light ? 0xFFFFEDD5 : 0xFF191518,
            light ? 0xFFFED7AA : 0xFF4D2E1A, light ? 0xFF9A3412 : 0xFFFDBA74, light ? 0xFFFFE4C7 : 0xFF352216,
            countViews, 0, () -> launchAudio(act, dlg)), lLp1);
        row1.addView(buildBentoCard(act, light, VectorGlyphView.ICON_VIDEO, "Videos", "Movies & reels",
            0xFF3B82F6, 0xFF2563EB, light ? 0xFFF3F8FF : 0xFF131D30, light ? 0xFFDBEAFE : 0xFF131826,
            light ? 0xFFBFDBFE : 0xFF233B66, light ? 0xFF1D4ED8 : 0xFF93C5FD, light ? 0xFFDCEBFF : 0xFF1B2B49,
            countViews, 1, () -> launchMedia(act, dlg, "video")), rLp1);
        sheet.addView(row1, r1Lp);

        LinearLayout row2 = new LinearLayout(act); row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.bottomMargin = dp(act, 14);
        LinearLayout.LayoutParams lLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lLp2.rightMargin = dp(act, 5.5f);
        LinearLayout.LayoutParams rLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); rLp2.leftMargin = dp(act, 5.5f);

        row2.addView(buildBentoCard(act, light, VectorGlyphView.ICON_IMAGE, "Images", "Photos & albums",
            0xFF10B981, 0xFF059669, light ? 0xFFF0FDF7 : 0xFF11241E, light ? 0xFFD1FAE5 : 0xFF111C1A,
            light ? 0xFFA7F3D0 : 0xFF1D4D3B, light ? 0xFF047857 : 0xFF6EE7B7, light ? 0xFFD2F8E7 : 0xFF17352A,
            countViews, 2, () -> launchMedia(act, dlg, "image")), lLp2);
        row2.addView(buildBentoCard(act, light, VectorGlyphView.ICON_PDF, "PDF Docs", "Files & eBooks",
            0xFFF43F5E, 0xFFE11D48, light ? 0xFFFFF4F6 : 0xFF28151D, light ? 0xFFFFE4E6 : 0xFF1E141A,
            light ? 0xFFFECDD3 : 0xFF562133, light ? 0xFFBE123C : 0xFFFDA4AF, light ? 0xFFFFDFE4 : 0xFF391A26,
            countViews, 3, () -> launchMedia(act, dlg, "pdf")), rLp2);
        sheet.addView(row2, r2Lp);

        LinearLayout foot = new LinearLayout(act); foot.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnDl = new TextView(act);
        btnDl.setText("Downloads"); btnDl.setTextColor(accent);
        btnDl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btnDl.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btnDl.setGravity(Gravity.CENTER);
        btnDl.setBackground(makePill(act, ThemeSyncManager.getAccentSoftBg(act), 0, rippleN, 14f));
        btnDl.setClickable(true); btnDl.setFocusable(true);
        btnDl.setOnClickListener(v -> {
            try { if (dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
            try { act.startActivity(new Intent(act, DownloadsLibraryActivity.class)); }
            catch (Throwable t) { Toast.makeText(act, "Downloads error: " + t.getMessage(), Toast.LENGTH_SHORT).show(); }
        });
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(0, dp(act, 44), 1f); dlLp.rightMargin = dp(act, 5.5f);
        foot.addView(btnDl, dlLp);

        TextView btnClose = new TextView(act);
        btnClose.setText("Close"); btnClose.setTextColor(txtPri);
        btnClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btnClose.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setBackground(makePill(act, pillBg, pillBrd, rippleN, 14f));
        btnClose.setClickable(true); btnClose.setFocusable(true);
        btnClose.setOnClickListener(v -> dismissSmooth.run());
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(0, dp(act, 44), 1f); clLp.leftMargin = dp(act, 5.5f);
        foot.addView(btnClose, clLp);
        sheet.addView(foot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        outer.addView(sheet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        dlg.setContentView(outer);

        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            win.setGravity(Gravity.BOTTOM); win.setWindowAnimations(0);
            try {
                WindowManager.LayoutParams lp = win.getAttributes();
                lp.dimAmount = light ? 0.36f : 0.60f;
                win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                win.setAttributes(lp);
                if (Build.VERSION.SDK_INT >= 21) {
                    win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                    win.setNavigationBarColor(light ? 0xFFF5F6FA : 0xFF0D1017);
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    WindowInsetsController ic = win.getInsetsController();
                    if (ic != null) {
                        int m = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                        ic.setSystemBarsAppearance(light ? m : 0, m);
                    }
                }
            } catch (Throwable ignored) {}
        }

        sheet.setTranslationY(dp(act, 140)); sheet.setAlpha(0f);
        dlg.show();
        sheet.animate().translationY(0f).alpha(1f).setDuration(230L).setInterpolator(new DecelerateInterpolator(2.2f)).start();

        final Context appCtx = act.getApplicationContext();
        new Thread(() -> {
            final int cAud = queryCountSafe(appCtx, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, MediaStore.MediaColumns.SIZE + ">0", null);
            final int cVid = queryCountSafe(appCtx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.MediaColumns.SIZE + ">0", null);
            final int cImg = queryCountSafe(appCtx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.MediaColumns.SIZE + ">0", null);
            final int cPdf = queryCountSafe(appCtx, MediaStore.Files.getContentUri("external"), MediaStore.Files.FileColumns.MIME_TYPE + "=?", new String[]{"application/pdf"});
            MAIN.post(() -> {
                if (!dlg.isShowing()) return;
                int[] vals = new int[]{cAud, cVid, cImg, cPdf};
                int total = 0; boolean anyOk = false;
                for (int i = 0; i < 4; i++) {
                    if (vals[i] >= 0) {
                        total += vals[i]; anyOk = true;
                        if (countViews[i] != null) countViews[i].setText(formatCount(vals[i]));
                    } else if (countViews[i] != null) {
                        countViews[i].setText("Open");
                    }
                }
                tvStat.setText(anyOk ? ("Device Storage  \u2022  " + formatCount(total) + " media files ready")
                    : "Device Media Hub  \u2022  Tap any category to open");
            });
        }, "mt-ml-counts").start();
    }

    private static View buildBentoCard(final Activity act, final boolean light, int iconKind, String title, String subtitle,
            int b1, int b2, int c1, int c2, int brd, int cntTxt, int cntBg, TextView[] out, int idx, final Runnable actRun) {
        int ripple = (b1 & 0x00FFFFFF) | (light ? 0x22000000 : 0x33000000);
        int txtPri = light ? 0xFF0F172A : 0xFFF8FAFC;
        int txtSec = light ? 0xFF64748B : 0xFF94A3B8;

        final LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(act, 14), dp(act, 14), dp(act, 14), dp(act, 14));
        card.setBackground(makeGradCard(act, c1, c2, brd, ripple, 20f));
        card.setClickable(true); card.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 21) card.setElevation(light ? dp(act, 2) : 0f);

        LinearLayout top = new LinearLayout(act); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout badge = new FrameLayout(act);
        GradientDrawable bdr = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{b1, b2});
        bdr.setCornerRadius(dp(act, 14)); badge.setBackground(bdr);
        if (Build.VERSION.SDK_INT >= 21) badge.setElevation(dp(act, 3));
        badge.addView(new VectorGlyphView(act, iconKind, Color.WHITE), new FrameLayout.LayoutParams(dp(act, 22), dp(act, 22), Gravity.CENTER));
        top.addView(badge, new LinearLayout.LayoutParams(dp(act, 42), dp(act, 42)));
        top.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));

        TextView tvCnt = new TextView(act);
        tvCnt.setText("\u2022\u2022\u2022"); tvCnt.setTextColor(cntTxt);
        tvCnt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tvCnt.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvCnt.setGravity(Gravity.CENTER);
        tvCnt.setPadding(dp(act, 8), dp(act, 3), dp(act, 8), dp(act, 3));
        tvCnt.setBackground(makePill(act, cntBg, 0, 0, 10f));
        tvCnt.setMinWidth(dp(act, 34));
        top.addView(tvCnt, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        out[idx] = tvCnt;

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = dp(act, 14); card.addView(top, tLp);

        TextView tvT = new TextView(act); tvT.setText(title); tvT.setTextColor(txtPri);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD)); tvT.setSingleLine(true);
        card.addView(tvT);

        TextView tvS = new TextView(act); tvS.setText(subtitle); tvS.setTextColor(txtSec);
        tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.4f); tvS.setSingleLine(true); tvS.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dp(act, 2); card.addView(tvS, sLp);

        card.setOnTouchListener((v, ev) -> {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80L).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start();
            return false;
        });
        card.setOnClickListener(v -> actRun.run());
        return card;
    }

    private static void launchAudio(Activity act, Dialog dlg) {
        try { if (dlg != null && dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
        try { act.startActivity(new Intent(act, DeviceAudioLibraryActivity.class)); }
        catch (Throwable t) { Toast.makeText(act, "Audio Library error: " + t.getMessage(), Toast.LENGTH_SHORT).show(); }
    }

    private static void launchMedia(Activity act, Dialog dlg, String mode) {
        try { if (dlg != null && dlg.isShowing()) dlg.dismiss(); } catch (Throwable ignored) {}
        try {
            Intent it = new Intent(act, DeviceMediaLibrariesActivity.class);
            it.putExtra("lib_mode", mode);
            act.startActivity(it);
        } catch (Throwable t) { Toast.makeText(act, "Library error: " + t.getMessage(), Toast.LENGTH_SHORT).show(); }
    }

    private static int queryCountSafe(Context ctx, Uri uri, String sel, String[] args) {
        Cursor c = null;
        try { c = ctx.getContentResolver().query(uri, new String[]{"_id"}, sel, args, null); return (c != null) ? c.getCount() : -1; }
        catch (Throwable ignored) { return -1; }
        finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} }
    }

    private static String formatCount(int n) {
        if (n >= 10000) return String.format(Locale.US, "%.0fK", n / 1000f);
        if (n >= 1000) return String.format(Locale.US, "%.1fK", n / 1000f);
        return String.valueOf(n);
    }

    private static final class VectorGlyphView extends View {
        static final int ICON_AUDIO = 0, ICON_VIDEO = 1, ICON_IMAGE = 2, ICON_PDF = 3, ICON_CLOSE = 4;
        private final int kind;
        private final Paint stP = new Paint(Paint.ANTI_ALIAS_FLAG), flP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path pth = new Path();
        private final RectF rc = new RectF();

        VectorGlyphView(Context c, int k, int col) {
            super(c); this.kind = k;
            stP.setColor(col); stP.setStyle(Paint.Style.STROKE); stP.setStrokeCap(Paint.Cap.ROUND); stP.setStrokeJoin(Paint.Join.ROUND);
            flP.setColor(col); flP.setStyle(Paint.Style.FILL);
        }

        @Override protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            float w = getWidth(), h = getHeight(); if (w <= 0f || h <= 0f) return;
            float s = Math.min(w, h), ox = (w - s) * 0.5f, oy = (h - s) * 0.5f;
            stP.setStrokeWidth(Math.max(2f, s * 0.105f));
            if (kind == ICON_CLOSE) {
                stP.setStrokeWidth(Math.max(2.2f, s * 0.145f));
                float p = s * 0.22f;
                cv.drawLine(ox + p, oy + p, ox + s - p, oy + s - p, stP);
                cv.drawLine(ox + s - p, oy + p, ox + p, oy + s - p, stP);
            } else if (kind == ICON_AUDIO) {
                float r = s * 0.145f;
                cv.drawCircle(ox + s * 0.28f, oy + s * 0.76f, r, flP);
                cv.drawCircle(ox + s * 0.72f, oy + s * 0.68f, r, flP);
                cv.drawLine(ox + s * 0.40f, oy + s * 0.74f, ox + s * 0.40f, oy + s * 0.24f, stP);
                cv.drawLine(ox + s * 0.84f, oy + s * 0.66f, ox + s * 0.84f, oy + s * 0.17f, stP);
                stP.setStrokeWidth(Math.max(2.8f, s * 0.14f));
                cv.drawLine(ox + s * 0.40f, oy + s * 0.24f, ox + s * 0.84f, oy + s * 0.17f, stP);
            } else if (kind == ICON_VIDEO) {
                rc.set(ox + s * 0.10f, oy + s * 0.18f, ox + s * 0.90f, oy + s * 0.82f);
                cv.drawRoundRect(rc, s * 0.16f, s * 0.16f, stP);
                pth.reset(); pth.moveTo(ox + s * 0.43f, oy + s * 0.36f); pth.lineTo(ox + s * 0.43f, oy + s * 0.64f); pth.lineTo(ox + s * 0.67f, oy + s * 0.50f); pth.close();
                cv.drawPath(pth, flP);
            } else if (kind == ICON_IMAGE) {
                rc.set(ox + s * 0.11f, oy + s * 0.14f, ox + s * 0.89f, oy + s * 0.86f);
                cv.drawRoundRect(rc, s * 0.16f, s * 0.16f, stP);
                cv.drawCircle(ox + s * 0.34f, oy + s * 0.36f, s * 0.085f, flP);
                pth.reset(); pth.moveTo(ox + s * 0.16f, oy + s * 0.78f); pth.lineTo(ox + s * 0.44f, oy + s * 0.50f);
                pth.lineTo(ox + s * 0.60f, oy + s * 0.65f); pth.lineTo(ox + s * 0.72f, oy + s * 0.53f); pth.lineTo(ox + s * 0.84f, oy + s * 0.78f); pth.close();
                cv.drawPath(pth, flP);
            } else if (kind == ICON_PDF) {
                pth.reset(); pth.moveTo(ox + s * 0.22f, oy + s * 0.12f); pth.lineTo(ox + s * 0.60f, oy + s * 0.12f);
                pth.lineTo(ox + s * 0.80f, oy + s * 0.32f); pth.lineTo(ox + s * 0.80f, oy + s * 0.88f); pth.lineTo(ox + s * 0.22f, oy + s * 0.88f); pth.close();
                cv.drawPath(pth, stP);
                cv.drawLine(ox + s * 0.58f, oy + s * 0.12f, ox + s * 0.58f, oy + s * 0.33f, stP);
                cv.drawLine(ox + s * 0.58f, oy + s * 0.33f, ox + s * 0.80f, oy + s * 0.33f, stP);
                stP.setStrokeWidth(Math.max(1.8f, s * 0.085f));
                cv.drawLine(ox + s * 0.35f, oy + s * 0.52f, ox + s * 0.67f, oy + s * 0.52f, stP);
                cv.drawLine(ox + s * 0.35f, oy + s * 0.69f, ox + s * 0.58f, oy + s * 0.69f, stP);
            }
        }
    }
}
