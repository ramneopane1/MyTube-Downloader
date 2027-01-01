package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.VideoView;

public class ThemeSyncManager {
    public static final String PREF_NAME = "mytube_theme_prefs_v1";
    public static final String KEY_MODE = "mode";
    public static final String KEY_ACCENT = "accent";
    private static final int TAG_STROKE_ADDED = 0x5A17E101;
    private static final int TAG_THEMED_STATE = 0x5A17E102;
    private static final int COL_OBSIDIAN_BG = 0xFF0D1017;
    private static final int COL_OBSIDIAN_CARD = 0xFF161B26;

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static void save(Context ctx, String mode, String accent) {
        if (ctx == null) return;
        String m = ("dark".equalsIgnoreCase(mode) || "light".equalsIgnoreCase(mode)) ? mode.toLowerCase() : "system";
        String a = normalizeAccent(accent);
        prefs(ctx).edit().putString(KEY_MODE, m).putString(KEY_ACCENT, a).commit();
    }

    public static boolean hasSaved(Context ctx) {
        if (ctx == null) return false;
        try {
            SharedPreferences p = prefs(ctx);
            return p.contains(KEY_ACCENT) || p.contains(KEY_MODE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String getMode(Context ctx) {
        if (ctx == null) return "system";
        String m = prefs(ctx).getString(KEY_MODE, "system");
        if ("dark".equalsIgnoreCase(m) || "light".equalsIgnoreCase(m)) return m.toLowerCase();
        return "system";
    }

    public static String normalizeAccent(String accent) {
        if (accent == null) return "orange";
        String a = accent.trim().toLowerCase();
        if ("blue".equals(a) || "green".equals(a) || "purple".equals(a) || "crimson".equals(a)) {
            return a;
        }
        return "orange";
    }

    public static String getAccentKey(Context ctx) {
        if (ctx == null) return "orange";
        return normalizeAccent(prefs(ctx).getString(KEY_ACCENT, "orange"));
    }

    public static String getAccentHex(Context ctx) {
        String k = getAccentKey(ctx);
        if ("blue".equals(k)) return "#4285F4";
        if ("green".equals(k)) return "#10B981";
        if ("purple".equals(k)) return "#8B5CF6";
        if ("crimson".equals(k)) return "#EF4444";
        return "#F97316";
    }

    public static int getAccentColor(Context ctx) {
        return Color.parseColor(getAccentHex(ctx));
    }

    public static int getAccentSoftBg(Context ctx) {
        boolean light = isLight(ctx);
        String k = getAccentKey(ctx);
        if (light) {
            if ("blue".equals(k)) return Color.parseColor("#EBF3FF");
            if ("green".equals(k)) return Color.parseColor("#E8FBF3");
            if ("purple".equals(k)) return Color.parseColor("#F3EEFF");
            if ("crimson".equals(k)) return Color.parseColor("#FEEFEF");
            return Color.parseColor("#FFF4EB");
        } else {
            if ("blue".equals(k)) return Color.parseColor("#162236");
            if ("green".equals(k)) return Color.parseColor("#122922");
            if ("purple".equals(k)) return Color.parseColor("#221936");
            if ("crimson".equals(k)) return Color.parseColor("#2E1719");
            return Color.parseColor("#261D15");
        }
    }

    public static boolean isLight(Context ctx) {
        String mode = getMode(ctx);
        if ("light".equals(mode)) return true;
        if ("dark".equals(mode)) return false;
        if (ctx == null) return false;
        try {
            int nm = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (nm == Configuration.UI_MODE_NIGHT_NO) return true;
            if (nm == Configuration.UI_MODE_NIGHT_YES) return false;
        } catch (Throwable ignored) {}
        return false;
    }

    public static int bgColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#F6F8FC") : Color.parseColor("#0D1017");
    }

    public static int headerColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#FFFFFF") : Color.parseColor("#121722");
    }

    public static int cardColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#FFFFFF") : Color.parseColor("#161B26");
    }

    public static int cardBorderColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#E2E8F0") : Color.parseColor("#262E3F");
    }

    public static int inputBgColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#FFFFFF") : Color.parseColor("#111622");
    }

    public static int textPrimary(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#0F172A") : Color.parseColor("#F3F6FC");
    }

    public static int textSecondary(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#64748B") : Color.parseColor("#94A3B8");
    }

    public static String mapSurfaceHex(Context ctx, String hex) {
        if (hex == null) return "#1A1E26";
        String u = hex.trim().toUpperCase();
        if ("#FF8A2B".equals(u) || "#E67624".equals(u) || "#FF9800".equals(u) || "#F97316".equals(u)) {
            return getAccentHex(ctx);
        }
        if (!isLight(ctx)) return hex;
        if ("#111318".equals(u) || "#10141C".equals(u) || "#141414".equals(u)) return "#F6F8FC";
        if ("#1A1E26".equals(u) || "#1C2331".equals(u) || "#161A22".equals(u) || "#1E2430".equals(u)) return "#FFFFFF";
        if ("#1E1A16".equals(u) || "#261D15".equals(u) || "#2E2216".equals(u)) return String.format("#%06X", (0xFFFFFF & getAccentSoftBg(ctx)));
        if ("#232938".equals(u) || "#252B3B".equals(u) || "#202634".equals(u)) return "#EEF2F7";
        return hex;
    }

    public static String mapStrokeHex(Context ctx, String hex) {
        if (hex == null) return null;
        String u = hex.trim().toUpperCase();
        if ("#FF8A2B".equals(u) || "#E67624".equals(u) || "#FF9800".equals(u) || "#F97316".equals(u)) {
            return getAccentHex(ctx);
        }
        if (!isLight(ctx)) return hex;
        if ("#2D3444".equals(u) || "#323A4C".equals(u) || "#3B4252".equals(u)) return "#E2E8F0";
        return hex;
    }

    @SuppressWarnings("deprecation")
    public static void syncSystemBars(Activity act) {
        if (act == null) return;
        syncWindowBars(act.getWindow(), act, bgColor(act));
    }

    @SuppressWarnings("deprecation")
    public static void syncDialogBars(Window w, Context ctx) {
        if (w == null || ctx == null) return;
        syncWindowBars(w, ctx, Color.TRANSPARENT);
    }

    @SuppressWarnings("deprecation")
    private static void syncWindowBars(final Window w, final Context ctx, final int barCol) {
        if (w == null || ctx == null) return;
        try {
            final boolean light = isLight(ctx);
            if (Build.VERSION.SDK_INT >= 21) {
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                if (barCol != Color.TRANSPARENT) {
                    w.setStatusBarColor(barCol);
                }
                w.setNavigationBarColor(barCol);
                if (Build.VERSION.SDK_INT >= 29) {
                    try { w.setNavigationBarContrastEnforced(false); } catch (Throwable ignored) {}
                }
            }
            final Runnable applyIcons = new Runnable() {
                @Override
                public void run() {
                    try {
                        if (Build.VERSION.SDK_INT >= 30) {
                            WindowInsetsController ic = w.getInsetsController();
                            if (ic != null) {
                                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                                ic.setSystemBarsAppearance(light ? mask : 0, mask);
                            }
                        } else if (Build.VERSION.SDK_INT >= 23) {
                            View dv = w.getDecorView();
                            if (dv != null) {
                                int vis = dv.getSystemUiVisibility();
                                int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                    | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
                                dv.setSystemUiVisibility(light ? (vis | flags) : (vis & ~flags));
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            };
            applyIcons.run();
            View dv = w.getDecorView();
            if (dv != null) dv.post(applyIcons);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    public static void applyBottomNavInsets(final View target, final int baseL, final int baseT, final int baseR, final int baseB) {
        if (target == null) return;
        target.setPadding(baseL, baseT, baseR, baseB);
        if (Build.VERSION.SDK_INT >= 20) {
            target.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    int bot = 0;
                    try {
                        if (Build.VERSION.SDK_INT >= 30) {
                            android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.ime());
                            bot = sys.bottom;
                        } else {
                            bot = insets.getSystemWindowInsetBottom();
                        }
                    } catch (Throwable ignored) {}
                    v.setPadding(baseL, baseT, baseR, baseB + Math.max(0, bot));
                    return insets;
                }
            });
            try { target.requestApplyInsets(); } catch (Throwable ignored) {}
        }
    }

    public static void rethemeTextTree(View root, Context ctx) {
        if (root == null || ctx == null) return;
        boolean light = isLight(ctx);
        int pri = textPrimary(ctx);
        int sec = textSecondary(ctx);
        int acc = getAccentColor(ctx);
        rethemeWalk(root, light, pri, sec, acc, false);
    }

    private static void rethemeWalk(View v, boolean light, int pri, int sec, int acc, boolean inMediaBox) {
        if (v == null || v.getVisibility() == View.GONE) return;
        boolean nowMedia = inMediaBox || isMediaThumbnailBox(v);
        if (!nowMedia && v instanceof TextView && !(v instanceof Button)) {
            TextView tv = (TextView) v;
            int col = tv.getCurrentTextColor();
            int rgb = col & 0x00FFFFFF;
            if (isOrangeAccentRgb(rgb)) {
                if (col != acc) tv.setTextColor(acc);
            } else if (light && tv.getBackground() == null) {
                if (isLightTextRgb(rgb)) {
                    if (col != pri) tv.setTextColor(pri);
                } else if (isMutedTextRgb(rgb)) {
                    if (col != sec) tv.setTextColor(sec);
                }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                rethemeWalk(vg.getChildAt(i), light, pri, sec, acc, nowMedia);
            }
        }
    }

    private static boolean isOrangeAccentRgb(int rgb) {
        if (rgb == 0xFF9800 || rgb == 0xFF8A2B || rgb == 0xF97316
            || rgb == 0xE67624 || rgb == 0xFF8800 || rgb == 0xFF6D00
            || rgb == 0xFF7A00 || rgb == 0xFB8C00 || rgb == 0xFF9000) {
            return true;
        }
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return r >= 230 && g >= 100 && g <= 165 && b <= 50;
    }

    private static boolean isLightTextRgb(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return r >= 210 && g >= 210 && b >= 210;
    }

    private static boolean isMutedTextRgb(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int spread = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
        return r >= 120 && r <= 209 && g >= 120 && g <= 209 && b >= 120 && b <= 209 && spread <= 45;
    }

    private static boolean isLightBgColor(int col) {
        if (Color.alpha(col) < 200) return false;
        int r = Color.red(col);
        int g = Color.green(col);
        int b = Color.blue(col);
        return (r * 299 + g * 587 + b * 114) >= 195000;
    }

    private static boolean isMediaThumbnailBox(View v) {
        if (!(v instanceof FrameLayout)) return false;
        FrameLayout fl = (FrameLayout) v;
        int n = fl.getChildCount();
        for (int i = 0; i < n; i++) {
            View c = fl.getChildAt(i);
            if (c instanceof ImageView || c instanceof VideoView) {
                return true;
            }
        }
        return false;
    }

    private static int mapDarkSurfaceColor(Context ctx, int color, boolean isThinDivider) {
        int a = Color.alpha(color);
        if (a < 220) return color;
        int rgb = color & 0x00FFFFFF;
        if (isOrangeAccentRgb(rgb)) {
            return getAccentColor(ctx);
        }
        if (!isLight(ctx)) {
            /* FLAGSHIP_DARK_OBSIDIAN_V266 */
            if (rgb == 0x10141C || rgb == 0x111318 || rgb == 0x141414 || rgb == 0x0F1218) return COL_OBSIDIAN_BG;
            if (rgb == 0x1A1E26 || rgb == 0x1C2331 || rgb == 0x161A22 || rgb == 0x1E2430) return COL_OBSIDIAN_CARD;
            return color;
        }
        if (rgb == 0x000000) return color;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int mx = Math.max(r, Math.max(g, b));
        int mn = Math.min(r, Math.min(g, b));
        int diff = mx - mn;

        if (mx <= 60 && r > b + 10 && r >= g) {
            return getAccentSoftBg(ctx);
        }
        boolean isNeutralOrSlate = (diff <= 12) || (b >= g && g >= r && diff <= 28);
        if (mx <= 62 && isNeutralOrSlate) {
            if (isThinDivider) return cardBorderColor(ctx);
            if (mx <= 25) return bgColor(ctx);
            return cardColor(ctx);
        }
        return color;
    }

    public static void attachLiveThemeObserver(final Activity act, final View root) {
        if (act == null || root == null) return;
        syncSystemBars(act);
        applyUniversalTree(root, act);
        try {
            final long[] lastPassMs = new long[]{0L};
            final int[] lastSig = new int[]{(isLight(act) ? 1 : 0) ^ (getAccentColor(act) << 1)};
            root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - lastPassMs[0] >= 400L) {
                        lastPassMs[0] = now;
                        int sig = (isLight(act) ? 1 : 0) ^ (getAccentColor(act) << 1);
                        if (sig != lastSig[0]) {
                            lastSig[0] = sig;
                            syncSystemBars(act);
                        }
                        applyUniversalTree(root, act);
                    }
                    return true;
                }
            });
        } catch (Throwable ignored) {}
    }

    public static void applyUniversalTree(View root, Context ctx) {
        if (root == null || ctx == null) return;
        boolean light = isLight(ctx);
        String accKey = getAccentKey(ctx);
        /* FLAGSHIP_DARK_OBSIDIAN_V266: always sync obsidian dark surfaces too */
        int pri = textPrimary(ctx);
        int sec = textSecondary(ctx);
        int acc = getAccentColor(ctx);
        int border = cardBorderColor(ctx);
        float density = ctx.getResources().getDisplayMetrics().density;
        universalWalk(root, ctx, light, pri, sec, acc, border, density, false);
    }

    private static void universalWalk(
        View v, Context ctx, boolean light, int pri, int sec, int acc, int border, float density, boolean inMediaBox
    ) {
        if (v == null || v.getVisibility() == View.GONE) return;
        if (v instanceof ImageView || v instanceof VideoView) return;

        final int stateSig = (light ? 1 : 0) ^ (acc << 1);
        boolean isGroup = (v instanceof ViewGroup);
        boolean alreadyStyled = (!isGroup) && Integer.valueOf(stateSig).equals(v.getTag(TAG_THEMED_STATE));
        if (alreadyStyled) return;
        boolean nowMediaBox = inMediaBox || isMediaThumbnailBox(v);
        boolean hasColoredOwnBg = false;
        boolean hasLightOwnBg = false;

        Drawable bg = v.getBackground();
        if (bg instanceof ColorDrawable) {
            int col = ((ColorDrawable) bg).getColor();
            if ((col & 0x00FFFFFF) == 0x000000 && Color.alpha(col) >= 240) {
                nowMediaBox = true;
            } else if (!nowMediaBox) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                boolean thin = (lp != null && lp.height > 0 && lp.height <= Math.round(3f * density));
                int mapped = mapDarkSurfaceColor(ctx, col, thin);
                if (mapped != col) {
                    v.setBackgroundColor(mapped);
                }
                if (isLightBgColor(mapped)) {
                    hasLightOwnBg = true;
                } else if (Color.alpha(mapped) >= 200) {
                    hasColoredOwnBg = true;
                }
            }
        } else if (bg instanceof GradientDrawable && Build.VERSION.SDK_INT >= 24 && !nowMediaBox) {
            try {
                GradientDrawable gd = (GradientDrawable) bg;
                ColorStateList csl = gd.getColor();
                if (csl != null) {
                    int col = csl.getDefaultColor();
                    int mapped = mapDarkSurfaceColor(ctx, col, false);
                    if (mapped != col) {
                        gd = (GradientDrawable) gd.mutate();
                        gd.setColor(mapped);
                        if (light && mapped == Color.WHITE) {
                            gd.setStroke(Math.max(1, Math.round(density)), border);
                            v.setTag(TAG_STROKE_ADDED, Boolean.TRUE);
                        }
                    }
                    if (isLightBgColor(mapped)) {
                        hasLightOwnBg = true;
                    } else if (Color.alpha(mapped) >= 200) {
                        hasColoredOwnBg = true;
                        if (Boolean.TRUE.equals(v.getTag(TAG_STROKE_ADDED))) {
                            gd = (GradientDrawable) gd.mutate();
                            gd.setStroke(0, 0);
                            v.setTag(TAG_STROKE_ADDED, null);
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (!nowMediaBox && v instanceof TextView) {
            TextView tv = (TextView) v;
            int col = tv.getCurrentTextColor();
            int rgb = col & 0x00FFFFFF;
            if (v instanceof Button) {
                if (light && hasLightOwnBg) {
                    if (col != pri) tv.setTextColor(pri);
                } else if (hasColoredOwnBg) {
                    if (col != Color.WHITE) tv.setTextColor(Color.WHITE);
                }
            } else if (isOrangeAccentRgb(rgb)) {
                if (col != acc) tv.setTextColor(acc);
            } else if (light && !hasColoredOwnBg) {
                if (isLightTextRgb(rgb)) {
                    if (col != pri) tv.setTextColor(pri);
                } else if (isMutedTextRgb(rgb)) {
                    if (col != sec) tv.setTextColor(sec);
                }
                if (v instanceof EditText) {
                    EditText et = (EditText) v;
                    if (et.getCurrentHintTextColor() != sec) {
                        et.setHintTextColor(sec);
                    }
                }
            }
        }

        if (!isGroup) v.setTag(TAG_THEMED_STATE, Integer.valueOf(stateSig));
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                universalWalk(vg.getChildAt(i), ctx, light, pri, sec, acc, border, density, nowMediaBox);
            }
        }
    }
}
