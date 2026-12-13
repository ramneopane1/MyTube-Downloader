package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ProVideoPlayer {
    public static final String PREF_RESUME = "mytube_vlc_resume_v1";
    private static final int VLC_ORANGE = 0xFFFF8800;

    public static String resumeKeyFor(File f) {
        if (f == null) return "";
        return "p_" + f.getAbsolutePath().hashCode() + "_" + f.length();
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static String fmtTime(long ms) {
        if (ms < 0) ms = 0;
        long sec = ms / 1000L;
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private static String fmtSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    private static TextView makePill(Context c, String txt, int bg, int padH, int padV, int sp) {
        TextView tv = new TextView(c);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(sp);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 18));
        tv.setBackground(gd);
        return tv;
    }

    private static void setPillBg(Context c, TextView tv, int bg) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 18));
        tv.setBackground(gd);
    }

    private static long parseTimeToMs(String raw) {
        if (raw == null) return -1L;
        String s = raw.trim();
        if (s.isEmpty()) return -1L;
        try {
            String[] parts = s.split(":");
            if (parts.length == 1) return Long.parseLong(parts[0]) * 1000L;
            if (parts.length == 2) return (Long.parseLong(parts[0]) * 60L + Long.parseLong(parts[1])) * 1000L;
            if (parts.length == 3) {
                return (Long.parseLong(parts[0]) * 3600L + Long.parseLong(parts[1]) * 60L + Long.parseLong(parts[2])) * 1000L;
            }
        } catch (Throwable ignored) {}
        return -1L;
    }

    private static File findMatchingSrt(File videoFile) {
        if (videoFile == null || videoFile.getParentFile() == null) return null;
        String nm = videoFile.getName();
        int dot = nm.lastIndexOf('.');
        String stem = dot > 0 ? nm.substring(0, dot) : nm;
        String[] exts = {".srt", ".ass", ".vtt"};
        for (String ext : exts) {
            File sub = new File(videoFile.getParentFile(), stem + ext);
            if (sub.exists() && sub.isFile()) return sub;
        }
        return null;
    }

    public static void show(final Activity act, final File file, final String titleText, final Runnable onShare) {
        if (act == null || file == null || !file.exists()) return;

        final boolean isPrivateTemp = (onShare == null) || file.getName().startsWith("vplay_");
        final String resumeKey = resumeKeyFor(file);
        final SharedPreferences resumeSp = act.getSharedPreferences(PREF_RESUME, Context.MODE_PRIVATE);

        final int origOrient = act.getRequestedOrientation();
        final Dialog dlg = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final Window win = dlg.getWindow();
        if (win != null) {
            win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            try {
                win.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                );
            } catch (Throwable ignored) {}
        }

        final FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(Color.BLACK);

        // Official LibVLC Video Layout
        final VLCVideoLayout videoLayout = new VLCVideoLayout(act);
        root.addView(videoLayout, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER
        ));

        // Gesture capture layer
        final View touchLayer = new View(act);
        touchLayer.setBackgroundColor(Color.TRANSPARENT);
        root.addView(touchLayer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // Center OSD pill
        final TextView osd = makePill(act, "", 0xCC111827, 16, 10, 15);
        osd.setVisibility(View.GONE);
        FrameLayout.LayoutParams osdLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        );
        osdLp.bottomMargin = dp(act, 76);
        root.addView(osd, osdLp);

        // VLC-style Vertical Brightness / 0-200% Volume Bar
        final LinearLayout levelBarBox = new LinearLayout(act);
        levelBarBox.setOrientation(LinearLayout.VERTICAL);
        levelBarBox.setGravity(Gravity.CENTER_HORIZONTAL);
        levelBarBox.setPadding(dp(act, 10), dp(act, 12), dp(act, 10), dp(act, 12));
        GradientDrawable lbBg = new GradientDrawable();
        lbBg.setColor(0xCC141414);
        lbBg.setCornerRadius(dp(act, 16));
        levelBarBox.setBackground(lbBg);
        levelBarBox.setVisibility(View.GONE);

        final TextView tvLevelIcon = new TextView(act);
        tvLevelIcon.setTextColor(Color.WHITE);
        tvLevelIcon.setTextSize(12);
        tvLevelIcon.setTypeface(null, Typeface.BOLD);
        levelBarBox.addView(tvLevelIcon);

        final int barTrackH = dp(act, 124);
        final FrameLayout levelTrack = new FrameLayout(act);
        GradientDrawable trkBg = new GradientDrawable();
        trkBg.setColor(0xFF3A3A3A);
        trkBg.setCornerRadius(dp(act, 4));
        levelTrack.setBackground(trkBg);

        final View levelFill = new View(act);
        final GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(VLC_ORANGE);
        fillBg.setCornerRadius(dp(act, 4));
        levelFill.setBackground(fillBg);
        levelTrack.addView(levelFill, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 1, Gravity.BOTTOM
        ));
        LinearLayout.LayoutParams ltlp = new LinearLayout.LayoutParams(dp(act, 8), barTrackH);
        ltlp.topMargin = dp(act, 8);
        ltlp.bottomMargin = dp(act, 8);
        levelBarBox.addView(levelTrack, ltlp);

        final TextView tvLevelPct = new TextView(act);
        tvLevelPct.setTextColor(Color.WHITE);
        tvLevelPct.setTextSize(11);
        tvLevelPct.setTypeface(null, Typeface.BOLD);
        levelBarBox.addView(tvLevelPct);

        final FrameLayout.LayoutParams levelBoxLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.END
        );
        levelBoxLp.leftMargin = dp(act, 24);
        levelBoxLp.rightMargin = dp(act, 24);
        root.addView(levelBarBox, levelBoxLp);

        // HUD Container
        final FrameLayout hud = new FrameLayout(act);
        root.addView(hud, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // --- TOP BAR ---
        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(0xB8000000);
        topBar.setPadding(dp(act, 10), dp(act, 12), dp(act, 10), dp(act, 12));

        TextView btnBack = makePill(act, "<", 0x55FFFFFF, 11, 6, 14);
        topBar.addView(btnBack);

        TextView tvTitle = new TextView(act);
        tvTitle.setText(titleText != null ? titleText : file.getName());
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(act, 10);
        tlp.rightMargin = dp(act, 8);
        topBar.addView(tvTitle, tlp);

        final TextView btnAbBadge = makePill(act, "A-B", 0xDDE65100, 9, 5, 11);
        btnAbBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ablp.rightMargin = dp(act, 6);
        topBar.addView(btnAbBadge, ablp);

        final TextView btnSpeed = makePill(act, "1.0x", 0xAA1E293B, 10, 6, 12);
        topBar.addView(btnSpeed);

        final TextView btnPip = makePill(act, "PiP", 0xAA0F766E, 10, 6, 12);
        LinearLayout.LayoutParams pipLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pipLp.leftMargin = dp(act, 6);
        topBar.addView(btnPip, pipLp);

        if (onShare != null) {
            TextView btnShare = makePill(act, "Share", 0xAA15803D, 9, 6, 12);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.leftMargin = dp(act, 6);
            topBar.addView(btnShare, slp);
            btnShare.setOnClickListener(v -> {
                try { onShare.run(); } catch (Throwable ignored) {}
            });
        }

        final TextView btnMore = makePill(act, "⋮", 0xAA334155, 11, 6, 14);
        LinearLayout.LayoutParams mblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mblp.leftMargin = dp(act, 6);
        topBar.addView(btnMore, mblp);

        hud.addView(topBar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ));

        // --- CENTER CONTROLS ---
        LinearLayout centerRow = new LinearLayout(act);
        centerRow.setOrientation(LinearLayout.HORIZONTAL);
        centerRow.setGravity(Gravity.CENTER);

        TextView btnRew = makePill(act, "-10s", 0xBB111827, 16, 12, 14);
        final TextView btnPlay = makePill(act, "Pause", 0xEEFF8800, 24, 14, 16);
        TextView btnFwd = makePill(act, "+10s", 0xBB111827, 16, 12, 14);

        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.leftMargin = dp(act, 18);
        mlp.rightMargin = dp(act, 18);
        centerRow.addView(btnRew);
        centerRow.addView(btnPlay, mlp);
        centerRow.addView(btnFwd);
        hud.addView(centerRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ));

        // --- BOTTOM BAR ---
        LinearLayout botBar = new LinearLayout(act);
        botBar.setOrientation(LinearLayout.VERTICAL);
        botBar.setBackgroundColor(0xC8000000);
        botBar.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 14));

        LinearLayout seekRow = new LinearLayout(act);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);

        final TextView tvCur = new TextView(act);
        tvCur.setText("00:00");
        tvCur.setTextColor(Color.WHITE);
        tvCur.setTextSize(12);

        final SeekBar seek = new SeekBar(act);
        try {
            if (seek.getProgressDrawable() != null) seek.getProgressDrawable().setColorFilter(VLC_ORANGE, android.graphics.PorterDuff.Mode.SRC_IN);
            if (seek.getThumb() != null) seek.getThumb().setColorFilter(VLC_ORANGE, android.graphics.PorterDuff.Mode.SRC_IN);
        } catch (Throwable ignored) {}
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        skLp.leftMargin = dp(act, 6);
        skLp.rightMargin = dp(act, 6);

        final TextView tvDur = new TextView(act);
        tvDur.setText("00:00");
        tvDur.setTextColor(0xFFCBD5E1);
        tvDur.setTextSize(12);

        seekRow.addView(tvCur);
        seekRow.addView(seek, skLp);
        seekRow.addView(tvDur);
        botBar.addView(seekRow);

        LinearLayout toolsRow = new LinearLayout(act);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trLp.topMargin = dp(act, 8);

        final TextView btnLock = makePill(act, "Lock", 0xAA1E293B, 9, 7, 11);
        final TextView btnTracks = makePill(act, "Tracks", 0xAA1E293B, 9, 7, 11);
        final TextView btnFit = makePill(act, "Best Fit", 0xAA1E293B, 9, 7, 11);
        final TextView btnLoop = makePill(act, "Loop", 0xAA1E293B, 9, 7, 11);
        final TextView btnMute = makePill(act, "Sound", 0xAA1E293B, 9, 7, 11);
        final TextView btnRot = makePill(act, "Rotate", 0xAA1E293B, 9, 7, 11);

        TextView[] tBtns = {btnLock, btnTracks, btnFit, btnLoop, btnMute, btnRot};
        for (int i = 0; i < tBtns.length; i++) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) blp.leftMargin = dp(act, 5);
            toolsRow.addView(tBtns[i], blp);
        }
        botBar.addView(toolsRow, trLp);

        hud.addView(botBar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ));

        // Floating Unlock button
        final TextView btnUnlock = makePill(act, "Unlock Screen", 0xDDE65100, 14, 9, 13);
        btnUnlock.setVisibility(View.GONE);
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START
        );
        ulp.leftMargin = dp(act, 14);
        ulp.topMargin = dp(act, 20);
        root.addView(btnUnlock, ulp);

        // --- INIT OFFICIAL LIBVLC ENGINE ---
        final ArrayList<String> vlcOpts = new ArrayList<>();
        vlcOpts.add("--no-drop-late-frames");
        vlcOpts.add("--no-skip-frames");
        vlcOpts.add("--audio-time-stretch");
        vlcOpts.add("--rtsp-tcp");

        final LibVLC libVLC;
        final org.videolan.libvlc.MediaPlayer vlcPlayer;
        try {
            libVLC = new LibVLC(act, vlcOpts);
            vlcPlayer = new org.videolan.libvlc.MediaPlayer(libVLC);
        } catch (Throwable t) {
            Toast.makeText(act, "LibVLC init error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }

        // --- STATE ---
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] draggingSeek = {false};
        final boolean[] isLocked = {false};
        final boolean[] isLoop = {false};
        final boolean[] isMuted = {false};
        final boolean[] showRemaining = {false};
        final boolean[] closed = {false};
        final boolean[] sleepEndOfVid = {false};
        final boolean[] isHolding2x = {false};
        final boolean[] resumedOnce = {false};
        final int[] rotMode = {0}; // 0=Auto, 1=Landscape, 2=Portrait
        final int[] fitMode = {0};
        final int[] boostPct = {0}; // 0..100 (VLC native 100..200%)
        final int[] eqPreset = {-1}; // -1=Off, 0..N=VLC presets
        final long[] abStart = {-1L};
        final long[] abEnd = {-1L};
        final long[] lastPosCache = {0L};
        final long[] lastDurCache = {0L};

        final float[] speeds = {0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f};
        final int[] spdIdx = {3};

        final org.videolan.libvlc.MediaPlayer.ScaleType[] scaleTypes = {
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_BEST_FIT,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_FIT_SCREEN,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_FILL,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_16_9,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_4_3,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_ORIGINAL
        };
        final String[] scaleNames = {"Best Fit", "Fit Screen", "Fill", "16:9", "4:3", "Original"};

        final Runnable hideOsd = () -> osd.setVisibility(View.GONE);
        final Runnable hideLevelBar = () -> levelBarBox.setVisibility(View.GONE);
        final Runnable hideUnlock = () -> btnUnlock.setVisibility(View.GONE);
        final Runnable hideHud = () -> {
            if (!closed[0] && vlcPlayer.isPlaying() && !draggingSeek[0]) hud.setVisibility(View.GONE);
        };

        final java.util.function.Consumer<String> flashOsd = msg -> {
            osd.setText(msg);
            osd.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideOsd);
            h.postDelayed(hideOsd, 1150);
        };

        final Runnable bumpHud = () -> {
            if (isLocked[0]) return;
            hud.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideHud);
            h.postDelayed(hideHud, 3600);
        };

        final java.util.function.Consumer<int[]> showLevelBar = args -> {
            boolean isVol = args[0] == 1;
            int pct = Math.max(0, Math.min(isVol ? 200 : 100, args[1]));
            levelBoxLp.gravity = Gravity.CENTER_VERTICAL | (isVol ? Gravity.END : Gravity.START);
            levelBarBox.setLayoutParams(levelBoxLp);
            tvLevelIcon.setText(isVol ? (pct == 0 ? "MUTE" : "VOL") : "BRI");
            tvLevelPct.setText(pct + "%");
            float maxScale = isVol ? 200f : 100f;
            int fillH = Math.max(dp(act, 3), Math.round((pct / maxScale) * barTrackH));
            ViewGroup.LayoutParams flp = levelFill.getLayoutParams();
            flp.height = fillH;
            levelFill.setLayoutParams(flp);
            fillBg.setColor(isVol ? (pct > 100 ? 0xFFFF5722 : VLC_ORANGE) : 0xFF38BDF8);
            levelBarBox.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideLevelBar);
            h.postDelayed(hideLevelBar, 1000);
        };

        final Runnable applyVlcVolume = () -> {
            try {
                vlcPlayer.setVolume(isMuted[0] ? 0 : (100 + boostPct[0]));
            } catch (Throwable ignored) {}
        };

        final Runnable sleepPauseTask = () -> {
            if (closed[0]) return;
            try {
                if (vlcPlayer.isPlaying()) vlcPlayer.pause();
                btnPlay.setText("Play");
                hud.setVisibility(View.VISIBLE);
                flashOsd.accept("Sleep Timer: Video Paused");
            } catch (Throwable ignored) {}
        };

        final Runnable updateAbUi = () -> {
            if (abStart[0] >= 0 && abEnd[0] > abStart[0]) {
                btnAbBadge.setText("A-B " + fmtTime(abStart[0]) + "-" + fmtTime(abEnd[0]));
                btnAbBadge.setVisibility(View.VISIBLE);
            } else if (abStart[0] >= 0) {
                btnAbBadge.setText("A: " + fmtTime(abStart[0]) + " (Set B)");
                btnAbBadge.setVisibility(View.VISIBLE);
            } else {
                btnAbBadge.setVisibility(View.GONE);
            }
        };

        final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (closed[0]) return;
                try {
                    long dur = vlcPlayer.getLength();
                    long pos = vlcPlayer.getTime();
                    if (dur > 0) {
                        lastDurCache[0] = dur;
                        if (pos >= 0) lastPosCache[0] = pos;
                        if (!resumedOnce[0] && !isPrivateTemp) {
                            resumedOnce[0] = true;
                            long savedPos = resumeSp.getLong(resumeKey, 0L);
                            if (savedPos > 3000L && savedPos < dur - 5000L) {
                                vlcPlayer.setTime(savedPos);
                                pos = savedPos;
                                flashOsd.accept("Resumed at " + fmtTime(savedPos));
                            }
                        }
                    }
                    if (abStart[0] >= 0 && abEnd[0] > abStart[0] + 400L && vlcPlayer.isPlaying() && pos >= abEnd[0]) {
                        vlcPlayer.setTime(abStart[0]);
                        pos = abStart[0];
                    }
                    if (dur > 0 && !draggingSeek[0]) {
                        seek.setMax((int) Math.min(Integer.MAX_VALUE, dur));
                        seek.setProgress((int) Math.max(0, Math.min(dur, pos)));
                        tvCur.setText(fmtTime(pos));
                        tvDur.setText(showRemaining[0] ? ("-" + fmtTime(Math.max(0L, dur - pos))) : fmtTime(dur));
                    }
                    btnPlay.setText(vlcPlayer.isPlaying() ? "Pause" : "Play");
                } catch (Throwable ignored) {}
                h.postDelayed(this, 220);
            }
        };

        // --- BUTTON ACTIONS ---
        btnBack.setOnClickListener(v -> dlg.dismiss());

        tvDur.setOnClickListener(v -> {
            showRemaining[0] = !showRemaining[0];
            if (lastDurCache[0] > 0) {
                tvDur.setText(showRemaining[0]
                    ? ("-" + fmtTime(Math.max(0L, lastDurCache[0] - lastPosCache[0])))
                    : fmtTime(lastDurCache[0]));
            }
            bumpHud.run();
        });

        btnAbBadge.setOnClickListener(v -> {
            if (abStart[0] >= 0 && abEnd[0] < 0) {
                long p = vlcPlayer.getTime();
                if (p > abStart[0] + 500L) {
                    abEnd[0] = p;
                    vlcPlayer.setTime(abStart[0]);
                    flashOsd.accept("A-B Loop Active");
                } else {
                    abStart[0] = -1L;
                    flashOsd.accept("A-B Cleared");
                }
            } else {
                abStart[0] = -1L;
                abEnd[0] = -1L;
                flashOsd.accept("A-B Loop Off");
            }
            updateAbUi.run();
            bumpHud.run();
        });

        btnSpeed.setOnClickListener(v -> {
            String[] labels = new String[speeds.length];
            for (int i = 0; i < speeds.length; i++) {
                labels[i] = speeds[i] + "x" + (i == spdIdx[0] ? "  ✓" : "");
            }
            new AlertDialog.Builder(act)
                .setTitle("VLC Playback Speed")
                .setItems(labels, (di, which) -> {
                    spdIdx[0] = which;
                    float sp = speeds[which];
                    btnSpeed.setText(sp + "x");
                    setPillBg(act, btnSpeed, sp == 1.0f ? 0xAA1E293B : 0xDDE65100);
                    try { vlcPlayer.setRate(sp); } catch (Throwable ignored) {}
                    flashOsd.accept("Speed: " + sp + "x");
                    bumpHud.run();
                })
                .show();
        });

        btnTracks.setOnClickListener(v -> {
            try {
                final List<String> labels = new ArrayList<>();
                final List<Integer> kinds = new ArrayList<>(); // 1=audio, 2=sub
                final List<Integer> ids = new ArrayList<>();

                int curAudio = vlcPlayer.getAudioTrack();
                org.videolan.libvlc.MediaPlayer.TrackDescription[] aTracks = vlcPlayer.getAudioTracks();
                if (aTracks != null) {
                    for (org.videolan.libvlc.MediaPlayer.TrackDescription td : aTracks) {
                        labels.add("Audio: " + td.name + (td.id == curAudio ? "  ✓" : ""));
                        kinds.add(1);
                        ids.add(td.id);
                    }
                }
                int curSub = vlcPlayer.getSpuTrack();
                org.videolan.libvlc.MediaPlayer.TrackDescription[] sTracks = vlcPlayer.getSpuTracks();
                if (sTracks != null) {
                    for (org.videolan.libvlc.MediaPlayer.TrackDescription td : sTracks) {
                        labels.add("Subtitle: " + td.name + (td.id == curSub ? "  ✓" : ""));
                        kinds.add(2);
                        ids.add(td.id);
                    }
                }
                if (labels.isEmpty()) {
                    flashOsd.accept("Koi extra audio/subtitle track nahi mila");
                    return;
                }
                new AlertDialog.Builder(act)
                    .setTitle("VLC Audio & Subtitles")
                    .setItems(labels.toArray(new String[0]), (di, which) -> {
                        int k = kinds.get(which);
                        int tid = ids.get(which);
                        try {
                            if (k == 1) {
                                vlcPlayer.setAudioTrack(tid);
                                flashOsd.accept("Audio switched");
                            } else {
                                vlcPlayer.setSpuTrack(tid);
                                flashOsd.accept(tid < 0 ? "Subtitles OFF" : "Subtitle ON");
                            }
                        } catch (Throwable ignored) {}
                    })
                    .setNegativeButton("Close", null)
                    .show();
            } catch (Throwable t) {
                flashOsd.accept("Tracks load nahi ho paye");
            }
        });

        btnMore.setOnClickListener(v -> {
            String abLabel = (abStart[0] < 0)
                ? "A-B Repeat: Set Point A"
                : (abEnd[0] < 0 ? "A-B Repeat: Set Point B" : "A-B Repeat: Clear Loop");
            String eqName = "Off";
            if (eqPreset[0] >= 0) {
                try { eqName = org.videolan.libvlc.MediaPlayer.Equalizer.getPresetName(eqPreset[0]); } catch (Throwable ignored) {}
            }
            String[] opts = {
                "Play as Audio (Background)",
                abLabel,
                "VLC Equalizer: " + eqName,
                "Audio Boost: " + (100 + boostPct[0]) + "%",
                "Sleep Timer",
                "Jump to Time",
                "Video Information"
            };
            new AlertDialog.Builder(act)
                .setTitle("VLC Controls")
                .setItems(opts, (di, which) -> {
                    if (which == 0) {
                        dlg.dismiss();
                        ProAudioPlayer.show(act, file, titleText != null ? titleText : file.getName(), onShare);
                    } else if (which == 1) {
                        if (abStart[0] < 0) {
                            abStart[0] = Math.max(0L, vlcPlayer.getTime());
                            abEnd[0] = -1L;
                            flashOsd.accept("Point A set: " + fmtTime(abStart[0]));
                        } else if (abEnd[0] < 0) {
                            long curP = vlcPlayer.getTime();
                            if (curP > abStart[0] + 500L) {
                                abEnd[0] = curP;
                                vlcPlayer.setTime(abStart[0]);
                                flashOsd.accept("A-B Loop: " + fmtTime(abStart[0]) + " - " + fmtTime(abEnd[0]));
                            } else {
                                flashOsd.accept("Point B, Point A ke baad set karein");
                            }
                        } else {
                            abStart[0] = -1L;
                            abEnd[0] = -1L;
                            flashOsd.accept("A-B Loop Cleared");
                        }
                        updateAbUi.run();
                    } else if (which == 2) {
                        int cnt = org.videolan.libvlc.MediaPlayer.Equalizer.getPresetCount();
                        final String[] eqLabels = new String[cnt + 1];
                        eqLabels[0] = "Off" + (eqPreset[0] < 0 ? "  ✓" : "");
                        for (int i = 0; i < cnt; i++) {
                            eqLabels[i + 1] = org.videolan.libvlc.MediaPlayer.Equalizer.getPresetName(i) + (eqPreset[0] == i ? "  ✓" : "");
                        }
                        new AlertDialog.Builder(act)
                            .setTitle("VLC 10-Band Equalizer")
                            .setItems(eqLabels, (d2, ew) -> {
                                if (ew == 0) {
                                    eqPreset[0] = -1;
                                    vlcPlayer.setEqualizer(null);
                                    flashOsd.accept("Equalizer Off");
                                } else {
                                    eqPreset[0] = ew - 1;
                                    org.videolan.libvlc.MediaPlayer.Equalizer eq =
                                        org.videolan.libvlc.MediaPlayer.Equalizer.createFromPreset(eqPreset[0]);
                                    vlcPlayer.setEqualizer(eq);
                                    flashOsd.accept("EQ: " + org.videolan.libvlc.MediaPlayer.Equalizer.getPresetName(eqPreset[0]));
                                }
                            })
                            .show();
                    } else if (which == 3) {
                        final String[] bOpts = {"100% (Normal)", "125%", "150%", "175%", "200% (VLC Max Boost)"};
                        final int[] bVals = {0, 25, 50, 75, 100};
                        new AlertDialog.Builder(act)
                            .setTitle("VLC Audio Boost")
                            .setItems(bOpts, (d2, bw) -> {
                                boostPct[0] = bVals[bw];
                                isMuted[0] = false;
                                applyVlcVolume.run();
                                flashOsd.accept("Volume: " + (100 + boostPct[0]) + "%");
                            })
                            .show();
                    } else if (which == 4) {
                        final String[] sOpts = {"Off", "10 Minutes", "15 Minutes", "30 Minutes", "45 Minutes", "60 Minutes", "End of Video"};
                        final int[] sMins = {0, 10, 15, 30, 45, 60, -1};
                        new AlertDialog.Builder(act)
                            .setTitle("Sleep Timer")
                            .setItems(sOpts, (d2, sw) -> {
                                h.removeCallbacks(sleepPauseTask);
                                sleepEndOfVid[0] = false;
                                int m = sMins[sw];
                                if (m == 0) {
                                    flashOsd.accept("Sleep Timer Off");
                                } else if (m == -1) {
                                    sleepEndOfVid[0] = true;
                                    flashOsd.accept("Video end par pause hoga");
                                } else {
                                    h.postDelayed(sleepPauseTask, m * 60000L);
                                    flashOsd.accept("Sleep Timer: " + m + " min");
                                }
                            })
                            .show();
                    } else if (which == 5) {
                        final EditText et = new EditText(act);
                        et.setHint("MM:SS (jaise 02:30)");
                        et.setInputType(InputType.TYPE_CLASS_TEXT);
                        et.setText(fmtTime(vlcPlayer.getTime()));
                        et.setPadding(dp(act, 18), dp(act, 12), dp(act, 18), dp(act, 12));
                        new AlertDialog.Builder(act)
                            .setTitle("Jump to Time")
                            .setView(et)
                            .setPositiveButton("Go", (d2, gw) -> {
                                long ms = parseTimeToMs(et.getText().toString());
                                long dur = Math.max(0L, vlcPlayer.getLength());
                                if (ms >= 0L && dur > 0L) {
                                    long clamped = Math.min(dur, ms);
                                    vlcPlayer.setTime(clamped);
                                    flashOsd.accept("Jumped to " + fmtTime(clamped));
                                } else {
                                    flashOsd.accept("Sahi format dalein (MM:SS)");
                                }
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                    } else if (which == 6) {
                        IMedia.VideoTrack vt = null;
                        try { vt = vlcPlayer.getCurrentVideoTrack(); } catch (Throwable ignored) {}
                        String resStr = (vt != null && vt.width > 0) ? (vt.width + " x " + vt.height + " (" + vt.codec + ")") : "Unknown";
                        String infoMsg = "Engine: Official LibVLC\nName: " + (titleText != null ? titleText : file.getName())
                            + "\nVideo: " + resStr
                            + "\nDuration: " + fmtTime(lastDurCache[0])
                            + "\nSize: " + fmtSize(file.length())
                            + "\nPath: " + file.getAbsolutePath();
                        new AlertDialog.Builder(act)
                            .setTitle("Video Information")
                            .setMessage(infoMsg)
                            .setPositiveButton("OK", null)
                            .show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
        });

        btnPip.setOnClickListener(v -> {
            try {
                if (Build.VERSION.SDK_INT < 26 || !act.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                    flashOsd.accept("PiP Android 8+ par supported hai");
                    return;
                }
                final ViewGroup decorContent = act.findViewById(android.R.id.content);
                if (decorContent == null) return;

                final FrameLayout pipHost = new FrameLayout(act);
                pipHost.setBackgroundColor(Color.BLACK);
                pipHost.setElevation(dp(act, 24));
                final VLCVideoLayout pipLayout = new VLCVideoLayout(act);
                pipHost.addView(pipLayout, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER
                ));
                decorContent.addView(pipHost, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ));

                final boolean[] enteredPip = {false};
                final boolean[] restored = {false};
                final Runnable restoreFull = () -> {
                    if (restored[0]) return;
                    restored[0] = true;
                    try { vlcPlayer.detachViews(); } catch (Throwable ignored) {}
                    try { decorContent.removeView(pipHost); } catch (Throwable ignored) {}
                    try {
                        if (!act.isFinishing() && !closed[0]) {
                            dlg.show();
                            vlcPlayer.attachViews(videoLayout, null, true, false);
                            vlcPlayer.setVideoScale(scaleTypes[fitMode[0]]);
                            bumpHud.run();
                        }
                    } catch (Throwable ignored) {}
                };

                vlcPlayer.detachViews();
                vlcPlayer.attachViews(pipLayout, null, true, false);

                pipHost.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or2, ob) -> {
                    boolean inPip = false;
                    try { inPip = act.isInPictureInPictureMode(); } catch (Throwable ignored) {}
                    if (inPip) enteredPip[0] = true;
                    else if (enteredPip[0]) pipHost.post(restoreFull);
                });

                try { dlg.hide(); } catch (Throwable ignored) {}
                android.app.PictureInPictureParams.Builder pb = new android.app.PictureInPictureParams.Builder();
                IMedia.VideoTrack vt = null;
                try { vt = vlcPlayer.getCurrentVideoTrack(); } catch (Throwable ignored) {}
                if (vt != null && vt.width > 0 && vt.height > 0 && (vt.width * 2.35f >= vt.height) && (vt.height * 2.35f >= vt.width)) {
                    pb.setAspectRatio(new android.util.Rational(vt.width, vt.height));
                }
                try {
                    if (!act.enterPictureInPictureMode(pb.build())) {
                        restoreFull.run();
                        flashOsd.accept("PiP start nahi ho paya");
                    }
                } catch (Throwable pe) {
                    restoreFull.run();
                    flashOsd.accept("PiP error: " + pe.getMessage());
                }
            } catch (Throwable e) {
                try { dlg.show(); } catch (Throwable ignored) {}
                flashOsd.accept("PiP error: " + e.getMessage());
            }
        });

        btnPlay.setOnClickListener(v -> {
            try {
                if (vlcPlayer.isPlaying()) {
                    vlcPlayer.pause();
                    btnPlay.setText("Play");
                    h.removeCallbacks(hideHud);
                } else {
                    vlcPlayer.play();
                    btnPlay.setText("Pause");
                    bumpHud.run();
                }
            } catch (Throwable ignored) {}
        });

        btnRew.setOnClickListener(v -> {
            try {
                long np = Math.max(0L, vlcPlayer.getTime() - 10000L);
                vlcPlayer.setTime(np);
                flashOsd.accept("<< 10s (" + fmtTime(np) + ")");
                bumpHud.run();
            } catch (Throwable ignored) {}
        });

        btnFwd.setOnClickListener(v -> {
            try {
                long dur = Math.max(0L, vlcPlayer.getLength());
                long np = Math.min(dur, vlcPlayer.getTime() + 10000L);
                vlcPlayer.setTime(np);
                flashOsd.accept("10s >> (" + fmtTime(np) + ")");
                bumpHud.run();
            } catch (Throwable ignored) {}
        });

        btnLock.setOnClickListener(v -> {
            isLocked[0] = true;
            hud.setVisibility(View.GONE);
            btnUnlock.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideUnlock);
            h.postDelayed(hideUnlock, 2500);
            flashOsd.accept("Screen Locked");
        });

        btnUnlock.setOnClickListener(v -> {
            isLocked[0] = false;
            btnUnlock.setVisibility(View.GONE);
            bumpHud.run();
            flashOsd.accept("Screen Unlocked");
        });

        btnFit.setOnClickListener(v -> {
            fitMode[0] = (fitMode[0] + 1) % scaleTypes.length;
            try { vlcPlayer.setVideoScale(scaleTypes[fitMode[0]]); } catch (Throwable ignored) {}
            btnFit.setText(scaleNames[fitMode[0]]);
            flashOsd.accept("Aspect: " + scaleNames[fitMode[0]]);
            bumpHud.run();
        });

        btnLoop.setOnClickListener(v -> {
            isLoop[0] = !isLoop[0];
            btnLoop.setText(isLoop[0] ? "Loop: On" : "Loop");
            setPillBg(act, btnLoop, isLoop[0] ? 0xDD15803D : 0xAA1E293B);
            flashOsd.accept(isLoop[0] ? "Repeat On" : "Repeat Off");
            bumpHud.run();
        });

        btnMute.setOnClickListener(v -> {
            isMuted[0] = !isMuted[0];
            applyVlcVolume.run();
            btnMute.setText(isMuted[0] ? "Muted" : "Sound");
            setPillBg(act, btnMute, isMuted[0] ? 0xDDB91C1C : 0xAA1E293B);
            flashOsd.accept(isMuted[0] ? "Audio Muted" : "Audio On");
            bumpHud.run();
        });

        btnRot.setOnClickListener(v -> {
            rotMode[0] = (rotMode[0] + 1) % 3;
            try {
                if (rotMode[0] == 1) {
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    flashOsd.accept("Landscape");
                } else if (rotMode[0] == 2) {
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                    flashOsd.accept("Portrait");
                } else {
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);
                    flashOsd.accept("Auto Rotate");
                }
            } catch (Throwable ignored) {}
            bumpHud.run();
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar sb) {
                draggingSeek[0] = true;
                h.removeCallbacks(hideHud);
            }
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    tvCur.setText(fmtTime(progress));
                    try { vlcPlayer.setTime(progress); } catch (Throwable ignored) {}
                }
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                draggingSeek[0] = false;
                bumpHud.run();
            }
        });

        // --- VLC GESTURES ---
        final AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        final int[] lastTapDir = {0};
        final long[] lastTapAt = {0L};
        final int[] accumSec = {0};
        final int[] dragMode = {0}; // 0=none, 1=bright, 2=vol, 3=seek

        final GestureDetector gd = new GestureDetector(act, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (isLocked[0]) {
                    btnUnlock.setVisibility(View.VISIBLE);
                    h.removeCallbacks(hideUnlock);
                    h.postDelayed(hideUnlock, 2500);
                    return true;
                }
                if (hud.getVisibility() == View.VISIBLE) hud.setVisibility(View.GONE);
                else bumpHud.run();
                return true;
            }

            @Override public void onLongPress(MotionEvent e) {
                if (isLocked[0] || dragMode[0] != 0) return;
                if (vlcPlayer.isPlaying()) {
                    isHolding2x[0] = true;
                    try { vlcPlayer.setRate(2.0f); } catch (Throwable ignored) {}
                    osd.setText("2.0x >> Fast Forward");
                    osd.setVisibility(View.VISIBLE);
                    h.removeCallbacks(hideOsd);
                }
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                if (isLocked[0]) return true;
                int w = Math.max(1, root.getWidth());
                float x = e.getX();
                if (x >= w * 0.34f && x <= w * 0.66f) {
                    if (vlcPlayer.isPlaying()) {
                        vlcPlayer.pause();
                        btnPlay.setText("Play");
                        flashOsd.accept("Paused");
                    } else {
                        vlcPlayer.play();
                        btnPlay.setText("Pause");
                        flashOsd.accept("Playing");
                    }
                    return true;
                }
                long dur = Math.max(0L, vlcPlayer.getLength());
                long cur = Math.max(0L, vlcPlayer.getTime());
                long now = System.currentTimeMillis();
                int dir = (x < w * 0.34f) ? -1 : 1;
                if (dir == lastTapDir[0] && (now - lastTapAt[0]) < 1200L) accumSec[0] += 10;
                else accumSec[0] = 10;
                lastTapDir[0] = dir;
                lastTapAt[0] = now;
                if (dir < 0) {
                    long np = Math.max(0L, cur - 10000L);
                    vlcPlayer.setTime(np);
                    flashOsd.accept("<< " + accumSec[0] + "s (" + fmtTime(np) + ")");
                } else {
                    long np = Math.min(dur, cur + 10000L);
                    vlcPlayer.setTime(np);
                    flashOsd.accept(accumSec[0] + "s >> (" + fmtTime(np) + ")");
                }
                return true;
            }
        });

        final float[] dX = {0f}, dY = {0f}, startBr = {0.5f};
        final int[] startVolPct = {50};
        final long[] startPos = {0L}, targetPos = {0L};
        final int slop = dp(act, 18);

        touchLayer.setOnTouchListener((v, ev) -> {
            gd.onTouchEvent(ev);
            if (isLocked[0]) return true;
            int actEv = ev.getActionMasked();
            if (actEv == MotionEvent.ACTION_DOWN) {
                dX[0] = ev.getX();
                dY[0] = ev.getY();
                dragMode[0] = 0;
                if (win != null) {
                    float sb = win.getAttributes().screenBrightness;
                    startBr[0] = (sb < 0f) ? 0.5f : sb;
                }
                if (am != null) {
                    int maxV = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    int curV = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    startVolPct[0] = Math.round((curV * 100f) / maxV) + boostPct[0];
                }
                startPos[0] = Math.max(0L, vlcPlayer.getTime());
                targetPos[0] = startPos[0];
            } else if (actEv == MotionEvent.ACTION_MOVE) {
                if (isHolding2x[0]) return true;
                float dx = ev.getX() - dX[0];
                float dy = ev.getY() - dY[0];
                int w = Math.max(1, root.getWidth());
                int ht = Math.max(1, root.getHeight());
                if (dragMode[0] == 0) {
                    if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx)) {
                        dragMode[0] = (dX[0] < w / 2f) ? 1 : 2;
                    } else if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        dragMode[0] = 3;
                    }
                }
                if (dragMode[0] == 1 && win != null) {
                    float nb = Math.max(0.03f, Math.min(1f, startBr[0] - (dy / (ht * 0.65f))));
                    WindowManager.LayoutParams lp = win.getAttributes();
                    lp.screenBrightness = nb;
                    win.setAttributes(lp);
                    int bp = Math.round(nb * 100);
                    showLevelBar.accept(new int[]{0, bp});
                    flashOsd.accept("Brightness: " + bp + "%");
                } else if (dragMode[0] == 2 && am != null) {
                    int maxV = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    int newPct = Math.max(0, Math.min(200, startVolPct[0] - Math.round((dy / (ht * 0.55f)) * 140f)));
                    isMuted[0] = (newPct == 0);
                    if (newPct <= 100) {
                        boostPct[0] = 0;
                        int nv = Math.round((newPct / 100f) * maxV);
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                        applyVlcVolume.run();
                        showLevelBar.accept(new int[]{1, newPct});
                        flashOsd.accept("Volume: " + newPct + "%");
                    } else {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, maxV, 0);
                        boostPct[0] = newPct - 100;
                        applyVlcVolume.run();
                        showLevelBar.accept(new int[]{1, newPct});
                        flashOsd.accept("Volume: " + newPct + "% (VLC Boost)");
                    }
                } else if (dragMode[0] == 3) {
                    long dur = Math.max(0L, vlcPlayer.getLength());
                    long deltaMs = Math.round((dx / w) * 90000f);
                    targetPos[0] = Math.max(0L, Math.min(dur, startPos[0] + deltaMs));
                    String sign = deltaMs >= 0 ? "+" : "-";
                    flashOsd.accept(fmtTime(targetPos[0]) + " (" + sign + (Math.abs(deltaMs) / 1000L) + "s)");
                }
            } else if (actEv == MotionEvent.ACTION_UP || actEv == MotionEvent.ACTION_CANCEL) {
                if (isHolding2x[0]) {
                    isHolding2x[0] = false;
                    try { vlcPlayer.setRate(speeds[spdIdx[0]]); } catch (Throwable ignored) {}
                    osd.setVisibility(View.GONE);
                }
                if (dragMode[0] == 3) {
                    try { vlcPlayer.setTime(targetPos[0]); } catch (Throwable ignored) {}
                }
                dragMode[0] = 0;
            }
            return true;
        });

        // --- LIBVLC EVENTS & PLAYBACK ---
        vlcPlayer.setEventListener(ev -> {
            if (closed[0]) return;
            if (ev.type == org.videolan.libvlc.MediaPlayer.Event.EndReached) {
                h.post(() -> {
                    if (closed[0]) return;
                    if (!isPrivateTemp) resumeSp.edit().remove(resumeKey).apply();
                    if (sleepEndOfVid[0]) {
                        sleepEndOfVid[0] = false;
                        isLoop[0] = false;
                        btnLoop.setText("Loop");
                        setPillBg(act, btnLoop, 0xAA1E293B);
                        btnPlay.setText("Play");
                        hud.setVisibility(View.VISIBLE);
                        flashOsd.accept("Sleep Timer: Video Complete");
                        return;
                    }
                    if (isLoop[0]) {
                        try {
                            Media m2 = new Media(libVLC, file.getAbsolutePath());
                            m2.setHWDecoderEnabled(true, false);
                            vlcPlayer.setMedia(m2);
                            m2.release();
                            vlcPlayer.play();
                        } catch (Throwable ignored) {}
                    } else {
                        btnPlay.setText("Play");
                        hud.setVisibility(View.VISIBLE);
                        h.removeCallbacks(hideHud);
                    }
                });
            } else if (ev.type == org.videolan.libvlc.MediaPlayer.Event.EncounteredError) {
                h.post(() -> {
                    if (!closed[0]) Toast.makeText(act, "Video play nahi ho paya", Toast.LENGTH_SHORT).show();
                });
            }
        });

        dlg.setOnDismissListener(d -> {
            closed[0] = true;
            if (!isPrivateTemp) {
                long p = lastPosCache[0];
                long dur = lastDurCache[0];
                if (dur > 10000L && p > 3000L && p < dur - 5000L) {
                    resumeSp.edit().putLong(resumeKey, p).apply();
                } else {
                    resumeSp.edit().remove(resumeKey).apply();
                }
            }
            h.removeCallbacksAndMessages(null);
            try { vlcPlayer.stop(); } catch (Throwable ignored) {}
            try { vlcPlayer.detachViews(); } catch (Throwable ignored) {}
            try { vlcPlayer.release(); } catch (Throwable ignored) {}
            try { libVLC.release(); } catch (Throwable ignored) {}
            try { act.setRequestedOrientation(origOrient); } catch (Throwable ignored) {}
        });

        dlg.setContentView(root);
        dlg.show();

        // Attach LibVLC surface & start playback
        vlcPlayer.attachViews(videoLayout, null, true, false);
        vlcPlayer.setVideoScale(scaleTypes[0]);
        Media media = new Media(libVLC, file.getAbsolutePath());
        media.setHWDecoderEnabled(true, false);
        vlcPlayer.setMedia(media);
        media.release();

        File sub = findMatchingSrt(file);
        if (sub != null) {
            try {
                vlcPlayer.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(sub), true);
            } catch (Throwable ignored) {}
        }

        vlcPlayer.play();
        h.post(ticker);
        bumpHud.run();
    }
}
