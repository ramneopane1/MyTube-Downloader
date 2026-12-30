package com.clipflowapps.clipflowsaver;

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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ShareOverlayUiHelper {
    private static final Pattern PAREN_SIZE_RX = Pattern.compile("\\s*\\(([^()]{1,22})\\)\\s*$");

    private static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    private static Drawable pill(Context c, int bg, int brd, int rip, float rDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg); gd.setCornerRadius(dp(c, rDp));
        if (brd != 0) gd.setStroke(Math.max(1, dp(c, 1f)), brd);
        if (Build.VERSION.SDK_INT >= 21 && rip != 0) {
            GradientDrawable mk = new GradientDrawable(); mk.setColor(Color.WHITE); mk.setCornerRadius(dp(c, rDp));
            return new RippleDrawable(ColorStateList.valueOf(rip), gd, mk);
        }
        return gd;
    }

    private static Drawable gradCard(Context c, int c1, int c2, int brd, int rip, float rDp) {
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        gd.setCornerRadius(dp(c, rDp)); gd.setStroke(Math.max(1, dp(c, 1f)), brd);
        if (Build.VERSION.SDK_INT >= 21 && rip != 0) {
            GradientDrawable mk = new GradientDrawable(); mk.setColor(Color.WHITE); mk.setCornerRadius(dp(c, rDp));
            return new RippleDrawable(ColorStateList.valueOf(rip), gd, mk);
        }
        return gd;
    }

    public static void styleCardAndHeader(Context ctx, LinearLayout root, String titleText, String metaText, boolean isLoading, View.OnClickListener closeClick) {
        if (ctx == null || root == null) return;
        boolean light = ThemeSyncManager.isLight(ctx);
        int acc = ThemeSyncManager.getAccentColor(ctx), accSoft = ThemeSyncManager.getAccentSoftBg(ctx);
        int bg = light ? 0xFFFFFFFF : 0xFF121722, brd = light ? 0xFFE2E8F0 : 0xFF253045;
        int pri = light ? 0xFF0F172A : 0xFFF8FAFC, sec = light ? 0xFF64748B : 0xFF94A3B8;
        int pBg = light ? 0xFFF1F5F9 : 0xFF1B2333, pBrd = light ? 0xFFE2E8F0 : 0xFF28344A;
        int ripN = light ? 0x180F172A : 0x26FFFFFF;

        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(ctx, 18), dp(ctx, 10), dp(ctx, 18), dp(ctx, 20));
        root.setBackground(pill(ctx, bg, brd, 0, 26f));
        if (Build.VERSION.SDK_INT >= 21) { root.setElevation(dp(ctx, 16)); root.setClipToOutline(true); }

        View handle = new View(ctx);
        handle.setBackground(pill(ctx, light ? 0xFFCBD5E1 : 0xFF39465E, 0, 0, 4f));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 4.5f));
        hLp.gravity = Gravity.CENTER_HORIZONTAL; hLp.bottomMargin = dp(ctx, 12);
        root.addView(handle, hLp);

        LinearLayout top = new LinearLayout(ctx); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trLp.bottomMargin = dp(ctx, 10);

        LinearLayout bp = new LinearLayout(ctx); bp.setOrientation(LinearLayout.HORIZONTAL); bp.setGravity(Gravity.CENTER_VERTICAL);
        bp.setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 11), dp(ctx, 5)); bp.setBackground(pill(ctx, accSoft, 0, 0, 12f));
        View dot = new View(ctx); GradientDrawable ddr = new GradientDrawable(); ddr.setShape(GradientDrawable.OVAL); ddr.setColor(acc);
        dot.setBackground(ddr); LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(ctx, 7), dp(ctx, 7)); dLp.rightMargin = dp(ctx, 6);
        bp.addView(dot, dLp);
        TextView tvB = new TextView(ctx); tvB.setText("MYTUBE TURBO"); tvB.setTextColor(acc);
        tvB.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); tvB.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        bp.addView(tvB); top.addView(bp);
        top.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));

        FrameLayout xBtn = new FrameLayout(ctx); xBtn.setBackground(pill(ctx, pBg, pBrd, ripN, 16f));
        xBtn.setClickable(true); xBtn.setFocusable(true);
        xBtn.addView(new GlyphView(ctx, GlyphView.ICON_CLOSE, sec), new FrameLayout.LayoutParams(dp(ctx, 14), dp(ctx, 14), Gravity.CENTER));
        if (closeClick != null) xBtn.setOnClickListener(closeClick);
        top.addView(xBtn, new LinearLayout.LayoutParams(dp(ctx, 32), dp(ctx, 32)));
        root.addView(top, trLp);

        TextView tvT = new TextView(ctx);
        tvT.setText((titleText != null && !titleText.trim().isEmpty()) ? titleText.trim() : "MyTube Downloader");
        tvT.setTextColor(pri); tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, isLoading ? 17.5f : 18f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setMaxLines(2); tvT.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = dp(ctx, (metaText != null && !metaText.trim().isEmpty()) ? 4 : 12);
        root.addView(tvT, tLp);

        if (metaText != null && !metaText.trim().isEmpty()) {
            TextView tvM = new TextView(ctx); tvM.setText(metaText.trim()); tvM.setTextColor(sec);
            tvM.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f); tvM.setSingleLine(true); tvM.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.bottomMargin = dp(ctx, 12); root.addView(tvM, mLp);
        }

        if (isLoading) {
            LinearLayout lc = new LinearLayout(ctx); lc.setOrientation(LinearLayout.HORIZONTAL); lc.setGravity(Gravity.CENTER_VERTICAL);
            lc.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12)); lc.setBackground(pill(ctx, pBg, pBrd, 0, 16f));
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.bottomMargin = dp(ctx, 12);
            ProgressBar pb = new ProgressBar(ctx, null, android.R.attr.progressBarStyleSmall); pb.setIndeterminate(true);
            try {
                if (Build.VERSION.SDK_INT >= 21) pb.setIndeterminateTintList(ColorStateList.valueOf(acc));
                else if (pb.getIndeterminateDrawable() != null) pb.getIndeterminateDrawable().setColorFilter(acc, PorterDuff.Mode.SRC_IN);
            } catch (Throwable ignored) {}
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22)); pLp.rightMargin = dp(ctx, 12);
            lc.addView(pb, pLp);
            TextView tvL = new TextView(ctx); tvL.setText("Fast turbo stream & qualities scan ho rahi hain...");
            tvL.setTextColor(pri); tvL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
            tvL.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            lc.addView(tvL, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            root.addView(lc, lLp);
        }
    }

    public static void addSectionLabel(Context ctx, LinearLayout list, String label) {
        if (ctx == null || list == null || label == null || label.isEmpty()) return;
        TextView tv = new TextView(ctx); tv.setText(label);
        tv.setTextColor(ThemeSyncManager.isLight(ctx) ? 0xFF64748B : 0xFF94A3B8);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f); tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = list.getChildCount() > 0 ? dp(ctx, 8) : dp(ctx, 2); lp.bottomMargin = dp(ctx, 6); lp.leftMargin = dp(ctx, 2);
        list.addView(tv, lp);
    }

    public static void addQualityRow(Context ctx, LinearLayout list, String kind, String rawLabel, View.OnClickListener click) {
        if (ctx == null || list == null) return;
        boolean light = ThemeSyncManager.isLight(ctx);
        String k = (kind != null) ? kind.trim().toLowerCase() : "v";
        boolean isVid = "v".equals(k) || "video".equals(k);
        boolean isPho = "photo".equals(k) || "batch".equals(k) || "image".equals(k);
        boolean isFil = "file".equals(k) || "pdf".equals(k);

        int b1, b2, c1, c2, brd, pTxt, pBg, gKind; String sub;
        if (isVid) {
            b1 = 0xFF3B82F6; b2 = 0xFF2563EB; c1 = light ? 0xFFF5F9FF : 0xFF152035; c2 = light ? 0xFFEBF3FF : 0xFF131A29;
            brd = light ? 0xFFBFDBFE : 0xFF243B64; pTxt = light ? 0xFF1D4ED8 : 0xFF93C5FD; pBg = light ? 0xFFDBEAFE : 0xFF1D3154;
            gKind = GlyphView.ICON_VIDEO; sub = "Parallel Turbo HD Video";
        } else if (isPho) {
            b1 = 0xFF8B5CF6; b2 = 0xFF7C3AED; c1 = light ? 0xFFF8F5FF : 0xFF1F1733; c2 = light ? 0xFFF0E9FF : 0xFF181427;
            brd = light ? 0xFFDDD6FE : 0xFF3E2A69; pTxt = light ? 0xFF6D28D9 : 0xFFC4B5FD; pBg = light ? 0xFFEDE9FE : 0xFF2D204D;
            gKind = GlyphView.ICON_PHOTO; sub = "HD Photo / Batch Save";
        } else if (isFil) {
            b1 = 0xFFF43F5E; b2 = 0xFFE11D48; c1 = light ? 0xFFFFF5F6 : 0xFF29161E; c2 = light ? 0xFFFFE9EC : 0xFF1F141A;
            brd = light ? 0xFFFECDD3 : 0xFF562235; pTxt = light ? 0xFFBE123C : 0xFFFDA4AF; pBg = light ? 0xFFFFE4E6 : 0xFF3D1A28;
            gKind = GlyphView.ICON_FILE; sub = "Direct File Save";
        } else {
            b1 = 0xFF10B981; b2 = 0xFF059669; c1 = light ? 0xFFF2FDF8 : 0xFF11251E; c2 = light ? 0xFFE3FAEF : 0xFF111D1A;
            brd = light ? 0xFFA7F3D0 : 0xFF1D4F3C; pTxt = light ? 0xFF047857 : 0xFF6EE7B7; pBg = light ? 0xFFD1FAE5 : 0xFF17382B;
            gKind = GlyphView.ICON_AUDIO; sub = "High-Speed Audio";
        }

        String mainT = (rawLabel != null) ? rawLabel.trim() : "Download", sz = "";
        Matcher m = PAREN_SIZE_RX.matcher(mainT);
        if (m.find()) { sz = m.group(1).trim(); String st = mainT.substring(0, m.start()).trim(); if (!st.isEmpty()) mainT = st; }

        int rip = (b1 & 0x00FFFFFF) | (light ? 0x22000000 : 0x33000000);
        LinearLayout row = new LinearLayout(ctx); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 12), dp(ctx, 11), dp(ctx, 12), dp(ctx, 11));
        row.setBackground(gradCard(ctx, c1, c2, brd, rip, 16f)); row.setClickable(true); row.setFocusable(true);

        FrameLayout bg = new FrameLayout(ctx);
        GradientDrawable bdr = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{b1, b2});
        bdr.setCornerRadius(dp(ctx, 12)); bg.setBackground(bdr);
        bg.addView(new GlyphView(ctx, gKind, Color.WHITE), new FrameLayout.LayoutParams(dp(ctx, 19), dp(ctx, 19), Gravity.CENTER));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38)); bLp.rightMargin = dp(ctx, 12);
        row.addView(bg, bLp);

        LinearLayout tc = new LinearLayout(ctx); tc.setOrientation(LinearLayout.VERTICAL);
        TextView tvT = new TextView(ctx); tvT.setText(mainT); tvT.setTextColor(light ? 0xFF0F172A : 0xFFF8FAFC);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f); tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setSingleLine(true); tvT.setEllipsize(TextUtils.TruncateAt.END); tc.addView(tvT);
        TextView tvS = new TextView(ctx); tvS.setText(sub); tvS.setTextColor(light ? 0xFF64748B : 0xFF94A3B8);
        tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f); tvS.setSingleLine(true); tc.addView(tvS);
        row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvP = new TextView(ctx);
        tvP.setText(!sz.isEmpty() ? sz : (isVid ? "HD" : (isPho ? "IMG" : (isFil ? "FILE" : "MP3"))));
        tvP.setTextColor(pTxt); tvP.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
        tvP.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvP.setPadding(dp(ctx, 9), dp(ctx, 4), dp(ctx, 9), dp(ctx, 4)); tvP.setBackground(pill(ctx, pBg, 0, 0, 10f));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.leftMargin = dp(ctx, 8); row.addView(tvP, pLp);

        row.setOnTouchListener((v, ev) -> {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(75L).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) v.animate().scaleX(1f).scaleY(1f).setDuration(110L).start();
            return false;
        });
        if (click != null) row.setOnClickListener(click);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(ctx, 8); list.addView(row, rLp);
    }

    public static void addActionPill(Context ctx, LinearLayout root, String label, boolean primary, View.OnClickListener click) {
        if (ctx == null || root == null) return;
        boolean light = ThemeSyncManager.isLight(ctx); int acc = ThemeSyncManager.getAccentColor(ctx);
        TextView btn = new TextView(ctx); btn.setText(label);
        btn.setTextColor(primary ? Color.WHITE : (light ? 0xFF0F172A : 0xFFE2E8F0));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setGravity(Gravity.CENTER); btn.setClickable(true); btn.setFocusable(true);
        btn.setBackground(pill(ctx, primary ? acc : (light ? 0xFFF1F5F9 : 0xFF1D2636),
            primary ? 0 : (light ? 0xFFE2E8F0 : 0xFF2D394F), primary ? 0x33FFFFFF : (light ? 0x180F172A : 0x26FFFFFF), 14f));
        if (click != null) btn.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 44));
        lp.topMargin = dp(ctx, primary ? 4 : 6); root.addView(btn, lp);
    }

    public static void animateEntrance(View v) {
        if (v == null) return;
        try {
            v.setTranslationY(dp(v.getContext(), 52)); v.setAlpha(0.15f);
            v.animate().translationY(0f).alpha(1f).setDuration(190L).setInterpolator(new DecelerateInterpolator(2.1f)).start();
        } catch (Throwable ignored) {}
    }

    private static final class GlyphView extends View {
        static final int ICON_VIDEO = 0, ICON_AUDIO = 1, ICON_PHOTO = 2, ICON_FILE = 3, ICON_CLOSE = 4;
        private final int kind;
        private final Paint stP = new Paint(Paint.ANTI_ALIAS_FLAG), flP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path pth = new Path();
        private final RectF rc = new RectF();

        GlyphView(Context c, int k, int col) {
            super(c); this.kind = k;
            stP.setColor(col); stP.setStyle(Paint.Style.STROKE); stP.setStrokeCap(Paint.Cap.ROUND); stP.setStrokeJoin(Paint.Join.ROUND);
            flP.setColor(col); flP.setStyle(Paint.Style.FILL);
        }

        @Override protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            float w = getWidth(), h = getHeight(); if (w <= 0f || h <= 0f) return;
            float s = Math.min(w, h), ox = (w - s) * 0.5f, oy = (h - s) * 0.5f;
            stP.setStrokeWidth(Math.max(2f, s * 0.11f));
            if (kind == ICON_CLOSE) {
                stP.setStrokeWidth(Math.max(2.2f, s * 0.15f)); float p = s * 0.22f;
                cv.drawLine(ox + p, oy + p, ox + s - p, oy + s - p, stP);
                cv.drawLine(ox + s - p, oy + p, ox + p, oy + s - p, stP);
            } else if (kind == ICON_VIDEO) {
                rc.set(ox + s * 0.10f, oy + s * 0.18f, ox + s * 0.90f, oy + s * 0.82f);
                cv.drawRoundRect(rc, s * 0.16f, s * 0.16f, stP);
                pth.reset(); pth.moveTo(ox + s * 0.43f, oy + s * 0.36f); pth.lineTo(ox + s * 0.43f, oy + s * 0.64f); pth.lineTo(ox + s * 0.68f, oy + s * 0.50f); pth.close();
                cv.drawPath(pth, flP);
            } else if (kind == ICON_AUDIO) {
                float r = s * 0.145f;
                cv.drawCircle(ox + s * 0.28f, oy + s * 0.76f, r, flP); cv.drawCircle(ox + s * 0.72f, oy + s * 0.68f, r, flP);
                cv.drawLine(ox + s * 0.40f, oy + s * 0.74f, ox + s * 0.40f, oy + s * 0.24f, stP);
                cv.drawLine(ox + s * 0.84f, oy + s * 0.66f, ox + s * 0.84f, oy + s * 0.17f, stP);
                stP.setStrokeWidth(Math.max(2.8f, s * 0.145f));
                cv.drawLine(ox + s * 0.40f, oy + s * 0.24f, ox + s * 0.84f, oy + s * 0.17f, stP);
            } else if (kind == ICON_PHOTO) {
                rc.set(ox + s * 0.11f, oy + s * 0.14f, ox + s * 0.89f, oy + s * 0.86f);
                cv.drawRoundRect(rc, s * 0.16f, s * 0.16f, stP);
                cv.drawCircle(ox + s * 0.34f, oy + s * 0.36f, s * 0.085f, flP);
                pth.reset(); pth.moveTo(ox + s * 0.16f, oy + s * 0.78f); pth.lineTo(ox + s * 0.45f, oy + s * 0.50f);
                pth.lineTo(ox + s * 0.62f, oy + s * 0.65f); pth.lineTo(ox + s * 0.74f, oy + s * 0.54f); pth.lineTo(ox + s * 0.84f, oy + s * 0.78f); pth.close();
                cv.drawPath(pth, flP);
            } else {
                pth.reset(); pth.moveTo(ox + s * 0.22f, oy + s * 0.12f); pth.lineTo(ox + s * 0.60f, oy + s * 0.12f);
                pth.lineTo(ox + s * 0.80f, oy + s * 0.32f); pth.lineTo(ox + s * 0.80f, oy + s * 0.88f); pth.lineTo(ox + s * 0.22f, oy + s * 0.88f); pth.close();
                cv.drawPath(pth, stP);
                cv.drawLine(ox + s * 0.58f, oy + s * 0.12f, ox + s * 0.58f, oy + s * 0.33f, stP);
                cv.drawLine(ox + s * 0.58f, oy + s * 0.33f, ox + s * 0.80f, oy + s * 0.33f, stP);
            }
        }
    }
}
