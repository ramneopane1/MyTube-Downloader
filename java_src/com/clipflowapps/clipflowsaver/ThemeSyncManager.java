package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

public class ThemeSyncManager {
    public static final String PREF_NAME = "mytube_theme_prefs_v1";
    public static final String KEY_MODE = "mode";
    public static final String KEY_ACCENT = "accent";

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static void save(Context ctx, String mode, String accent) {
        if (ctx == null) return;
        String m = ("dark".equalsIgnoreCase(mode) || "light".equalsIgnoreCase(mode)) ? mode.toLowerCase() : "system";
        String a = normalizeAccent(accent);
        prefs(ctx).edit().putString(KEY_MODE, m).putString(KEY_ACCENT, a).apply();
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
        return isLight(ctx) ? Color.parseColor("#F5F6FA") : Color.parseColor("#10141C");
    }

    public static int headerColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#FFFFFF") : Color.parseColor("#1A1E26");
    }

    public static int cardColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#FFFFFF") : Color.parseColor("#1C2331");
    }

    public static int cardBorderColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#DCE2EC") : Color.parseColor("#2D3444");
    }

    public static int inputBgColor(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#FFFFFF") : Color.parseColor("#171E2B");
    }

    public static int textPrimary(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#141821") : Color.WHITE;
    }

    public static int textSecondary(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#556274") : Color.parseColor("#9FB0C3");
    }

    public static String mapSurfaceHex(Context ctx, String hex) {
        if (hex == null) return "#1A1E26";
        String u = hex.trim().toUpperCase();
        if ("#FF8A2B".equals(u) || "#E67624".equals(u) || "#FF9800".equals(u) || "#F97316".equals(u)) {
            return getAccentHex(ctx);
        }
        if (!isLight(ctx)) return hex;
        if ("#111318".equals(u) || "#10141C".equals(u) || "#141414".equals(u)) return "#F5F6FA";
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
        if ("#2D3444".equals(u) || "#323A4C".equals(u) || "#3B4252".equals(u)) return "#DCE2EC";
        return hex;
    }

    @SuppressWarnings("deprecation")
    public static void syncSystemBars(Activity act) {
        if (act == null) return;
        try {
            Window w = act.getWindow();
            if (w == null) return;
            boolean light = isLight(act);
            int barCol = bgColor(act);
            if (Build.VERSION.SDK_INT >= 21) {
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                w.setStatusBarColor(barCol);
                w.setNavigationBarColor(barCol);
            }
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

    public static void rethemeTextTree(View root, Context ctx) {
        if (root == null || ctx == null) return;
        boolean light = isLight(ctx);
        int pri = textPrimary(ctx);
        int sec = textSecondary(ctx);
        int acc = getAccentColor(ctx);
        rethemeWalk(root, light, pri, sec, acc);
    }

    private static void rethemeWalk(View v, boolean light, int pri, int sec, int acc) {
        if (v instanceof TextView && !(v instanceof Button)) {
            TextView tv = (TextView) v;
            int col = tv.getCurrentTextColor();
            int rgb = col & 0x00FFFFFF;
            if (rgb == 0xFF9800 || rgb == 0xFF8A2B || rgb == 0xF97316 || rgb == 0xE67624) {
                tv.setTextColor(acc);
            } else if (light && tv.getBackground() == null) {
                if (rgb == 0xFFFFFF || rgb == 0xDCE2EC || rgb == 0xD6DCE6 || rgb == 0xF0F4F8) {
                    tv.setTextColor(pri);
                } else if (rgb == 0x90A4AE || rgb == 0x9FB0C3 || rgb == 0x9BA4B5 || rgb == 0xA0A8B8 || rgb == 0x78909C) {
                    tv.setTextColor(sec);
                }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                rethemeWalk(vg.getChildAt(i), light, pri, sec, acc);
            }
        }
    }
}
