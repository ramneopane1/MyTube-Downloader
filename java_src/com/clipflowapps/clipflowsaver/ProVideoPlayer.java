package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.io.File;
import java.util.Locale;

public class ProVideoPlayer {

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static String fmtTime(int ms) {
        if (ms < 0) ms = 0;
        int sec = ms / 1000;
        int h = sec / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private static TextView makePill(Context c, String txt, int bg, int padH, int padV, int sp) {
        TextView tv = new TextView(c);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(sp);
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

    public static void show(final Activity act, final File file, final String titleText, final Runnable onShare) {
        if (act == null || file == null || !file.exists()) return;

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

        final VideoView vv = new VideoView(act);
        FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER
        );
        root.addView(vv, vlp);

        // Gesture capture layer
        final View touchLayer = new View(act);
        touchLayer.setBackgroundColor(Color.TRANSPARENT);
        root.addView(touchLayer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // Center OSD feedback pill (Volume / Brightness / Seek / Lock)
        final TextView osd = makePill(act, "", 0xCC111827, 16, 10, 15);
        osd.setVisibility(View.GONE);
        FrameLayout.LayoutParams osdLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        );
        osdLp.bottomMargin = dp(act, 72);
        root.addView(osd, osdLp);

        // HUD Container (Top + Center + Bottom)
        final FrameLayout hud = new FrameLayout(act);
        root.addView(hud, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // --- TOP BAR ---
        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(0xB3000000);
        topBar.setPadding(dp(act, 10), dp(act, 12), dp(act, 10), dp(act, 12));

        TextView btnBack = makePill(act, "< Back", 0x66FFFFFF, 10, 6, 13);
        topBar.addView(btnBack);

        TextView tvTitle = new TextView(act);
        tvTitle.setText(titleText != null ? titleText : file.getName());
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(14);
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(act, 10);
        tlp.rightMargin = dp(act, 8);
        topBar.addView(tvTitle, tlp);

        final TextView btnSpeed = makePill(act, "1.0x", 0xAA1E293B, 10, 6, 12);
        topBar.addView(btnSpeed);
        final TextView btnPip = makePill(act, "PiP", 0xAA0F766E, 10, 6, 12);
        LinearLayout.LayoutParams pipLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pipLp.leftMargin = dp(act, 6);
        topBar.addView(btnPip, pipLp);

        if (onShare != null) {
            TextView btnShare = makePill(act, "Share", 0xAA15803D, 10, 6, 12);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            slp.leftMargin = dp(act, 6);
            topBar.addView(btnShare, slp);
            btnShare.setOnClickListener(v -> {
                try { onShare.run(); } catch (Throwable ignored) {}
            });
        }
        hud.addView(topBar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ));

        // --- CENTER CONTROLS (-10s | Play/Pause | +10s) ---
        LinearLayout centerRow = new LinearLayout(act);
        centerRow.setOrientation(LinearLayout.HORIZONTAL);
        centerRow.setGravity(Gravity.CENTER);

        TextView btnRew = makePill(act, "-10s", 0xAA0F172A, 16, 12, 14);
        final TextView btnPlay = makePill(act, "Pause", 0xDD2563EB, 24, 14, 16);
        TextView btnFwd = makePill(act, "+10s", 0xAA0F172A, 16, 12, 14);

        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        mlp.leftMargin = dp(act, 18);
        mlp.rightMargin = dp(act, 18);
        centerRow.addView(btnRew);
        centerRow.addView(btnPlay, mlp);
        centerRow.addView(btnFwd);
        hud.addView(centerRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ));

        // --- BOTTOM BAR (SeekBar + Pro Tools) ---
        LinearLayout botBar = new LinearLayout(act);
        botBar.setOrientation(LinearLayout.VERTICAL);
        botBar.setBackgroundColor(0xC0000000);
        botBar.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 14));

        LinearLayout seekRow = new LinearLayout(act);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);

        final TextView tvCur = new TextView(act);
        tvCur.setText("00:00");
        tvCur.setTextColor(Color.WHITE);
        tvCur.setTextSize(12);

        final SeekBar seek = new SeekBar(act);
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
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        trLp.topMargin = dp(act, 8);

        final TextView btnLock = makePill(act, "Lock", 0xAA1E293B, 11, 7, 12);
        final TextView btnFit = makePill(act, "Fit", 0xAA1E293B, 11, 7, 12);
        final TextView btnLoop = makePill(act, "Loop: Off", 0xAA1E293B, 11, 7, 12);
        final TextView btnMute = makePill(act, "Sound", 0xAA1E293B, 11, 7, 12);
        final TextView btnRot = makePill(act, "Rotate", 0xAA1E293B, 11, 7, 12);

        TextView[] tBtns = {btnLock, btnFit, btnLoop, btnMute, btnRot};
        for (int i = 0; i < tBtns.length; i++) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (i > 0) blp.leftMargin = dp(act, 6);
            toolsRow.addView(tBtns[i], blp);
        }
        botBar.addView(toolsRow, trLp);

        hud.addView(botBar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ));

        // Floating Unlock button (only visible when screen is locked)
        final TextView btnUnlock = makePill(act, "Unlock Screen", 0xDDE65100, 14, 9, 13);
        btnUnlock.setVisibility(View.GONE);
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START
        );
        ulp.leftMargin = dp(act, 14);
        ulp.topMargin = dp(act, 20);
        root.addView(btnUnlock, ulp);

        // --- STATE ---
        final Handler h = new Handler(Looper.getMainLooper());
        final MediaPlayer[] mpRef = {null};
        final boolean[] draggingSeek = {false};
        final boolean[] isLocked = {false};
        final boolean[] isLoop = {false};
        final boolean[] isMuted = {false};
        final boolean[] isLand = {false};
        final boolean[] closed = {false};
        final int[] fitMode = {0}; // 0=Fit, 1=Zoom, 2=Full
        final float[] speeds = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        final int[] spdIdx = {2};

        final Runnable hideOsd = () -> osd.setVisibility(View.GONE);
        final Runnable hideUnlock = () -> btnUnlock.setVisibility(View.GONE);
        final Runnable hideHud = () -> {
            if (!closed[0] && vv.isPlaying() && !draggingSeek[0]) hud.setVisibility(View.GONE);
        };

        final Runnable showOsdRunner = new Runnable() {
            @Override public void run() {}
        };

        final java.util.function.Consumer<String> flashOsd = msg -> {
            osd.setText(msg);
            osd.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideOsd);
            h.postDelayed(hideOsd, 1100);
        };

        final Runnable bumpHud = () -> {
            if (isLocked[0]) return;
            hud.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideHud);
            h.postDelayed(hideHud, 3500);
        };

        final Runnable applyScale = () -> {
            int rw = root.getWidth(), rh = root.getHeight();
            int vw = vv.getWidth(), vh = vv.getHeight();
            if (rw <= 0 || rh <= 0 || vw <= 0 || vh <= 0) return;
            if (fitMode[0] == 0) {
                vv.setScaleX(1f); vv.setScaleY(1f);
                btnFit.setText("Fit");
            } else if (fitMode[0] == 1) {
                float sx = (float) rw / vw, sy = (float) rh / vh;
                float sc = Math.max(sx, sy);
                if (sc < 1.08f) sc = 1.28f;
                vv.setScaleX(sc); vv.setScaleY(sc);
                btnFit.setText("Zoom");
            } else {
                vv.setScaleX((float) rw / vw);
                vv.setScaleY((float) rh / vh);
                btnFit.setText("Full");
            }
        };

        final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (closed[0]) return;
                try {
                    int dur = vv.getDuration();
                    int pos = vv.getCurrentPosition();
                    if (dur > 0 && !draggingSeek[0]) {
                        seek.setMax(dur);
                        seek.setProgress(pos);
                        tvCur.setText(fmtTime(pos));
                        tvDur.setText(fmtTime(dur));
                    }
                    btnPlay.setText(vv.isPlaying() ? "Pause" : "Play");
                } catch (Throwable ignored) {}
                h.postDelayed(this, 250);
            }
        };

        // --- BUTTON ACTIONS ---
        btnBack.setOnClickListener(v -> dlg.dismiss());
        btnPip.setOnClickListener(v -> {
            try {
                if (Build.VERSION.SDK_INT < 26 || !act.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                    flashOsd.accept("PiP Android 8+ par supported hai");
                    return;
                }
                final ViewGroup decorContent = act.findViewById(android.R.id.content);
                if (decorContent == null) return;
                final int resumeMs = Math.max(0, vv.getCurrentPosition());
                final boolean shouldPlay = vv.isPlaying();
                final float curSpd = speeds[spdIdx[0]];
                try { vv.pause(); } catch (Throwable ignored) {}

                final FrameLayout pipHost = new FrameLayout(act);
                pipHost.setBackgroundColor(Color.BLACK);
                pipHost.setElevation(dp(act, 24));
                final VideoView pipVv = new VideoView(act);
                FrameLayout.LayoutParams pvlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, android.view.Gravity.CENTER);
                pipHost.addView(pipVv, pvlp);
                decorContent.addView(pipHost, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                final boolean[] enteredPip = new boolean[]{false};
                final boolean[] restored = new boolean[]{false};
                final Runnable restoreFull = () -> {
                    if (restored[0]) return;
                    restored[0] = true;
                    int backPos = resumeMs;
                    boolean stillPlaying = shouldPlay;
                    try {
                        backPos = Math.max(0, pipVv.getCurrentPosition());
                        stillPlaying = pipVv.isPlaying();
                        pipVv.stopPlayback();
                    } catch (Throwable ignored) {}
                    try { decorContent.removeView(pipHost); } catch (Throwable ignored) {}
                    try {
                        if (!act.isFinishing()) {
                            dlg.show();
                            vv.seekTo(backPos);
                            if (stillPlaying) {
                                vv.start();
                                btnPlay.setText("Pause");
                            } else {
                                btnPlay.setText("Play");
                            }
                            bumpHud.run();
                        }
                    } catch (Throwable ignored) {}
                };

                pipVv.setOnPreparedListener(mp -> {
                    try {
                        mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(curSpd));
                    } catch (Throwable ignored) {}
                    try {
                        pipVv.seekTo(resumeMs);
                        if (shouldPlay) pipVv.start();
                    } catch (Throwable ignored) {}
                });
                pipVv.setOnCompletionListener(mp -> {
                    restored[0] = true;
                    try { decorContent.removeView(pipHost); } catch (Throwable ignored) {}
                    try { dlg.dismiss(); } catch (Throwable ignored) {}
                });
                pipVv.setVideoURI(android.net.Uri.fromFile(file));

                pipHost.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or2, ob) -> {
                    boolean inPip = false;
                    try { inPip = act.isInPictureInPictureMode(); } catch (Throwable ignored) {}
                    if (inPip) {
                        enteredPip[0] = true;
                    } else if (enteredPip[0]) {
                        pipHost.post(restoreFull);
                    }
                });

                try { dlg.hide(); } catch (Throwable ignored) {}
                android.app.PictureInPictureParams.Builder pb = new android.app.PictureInPictureParams.Builder();
                int vw = vv.getWidth();
                int vh = vv.getHeight();
                if (vw > 0 && vh > 0 && (vw * 2.35f >= vh) && (vh * 2.35f >= vw)) {
                    pb.setAspectRatio(new android.util.Rational(vw, vh));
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
                if (vv.isPlaying()) {
                    vv.pause();
                    btnPlay.setText("Play");
                    h.removeCallbacks(hideHud);
                } else {
                    vv.start();
                    btnPlay.setText("Pause");
                    bumpHud.run();
                }
            } catch (Throwable ignored) {}
        });

        btnRew.setOnClickListener(v -> {
            try {
                int np = Math.max(0, vv.getCurrentPosition() - 10000);
                vv.seekTo(np);
                flashOsd.accept("<< 10s (" + fmtTime(np) + ")");
                bumpHud.run();
            } catch (Throwable ignored) {}
        });

        btnFwd.setOnClickListener(v -> {
            try {
                int dur = vv.getDuration();
                int np = Math.min(Math.max(0, dur), vv.getCurrentPosition() + 10000);
                vv.seekTo(np);
                flashOsd.accept("10s >> (" + fmtTime(np) + ")");
                bumpHud.run();
            } catch (Throwable ignored) {}
        });

        btnSpeed.setOnClickListener(v -> {
            spdIdx[0] = (spdIdx[0] + 1) % speeds.length;
            float sp = speeds[spdIdx[0]];
            btnSpeed.setText(sp + "x");
            setPillBg(act, btnSpeed, sp == 1.0f ? 0xAA1E293B : 0xDDE65100);
            try {
                if (Build.VERSION.SDK_INT >= 23 && mpRef[0] != null) {
                    boolean wasPlaying = vv.isPlaying();
                    PlaybackParams pp = mpRef[0].getPlaybackParams();
                    pp.setSpeed(sp);
                    mpRef[0].setPlaybackParams(pp);
                    if (!wasPlaying) vv.pause();
                }
            } catch (Throwable ignored) {}
            flashOsd.accept("Speed: " + sp + "x");
            bumpHud.run();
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
            fitMode[0] = (fitMode[0] + 1) % 3;
            applyScale.run();
            flashOsd.accept("Screen: " + btnFit.getText());
            bumpHud.run();
        });

        btnLoop.setOnClickListener(v -> {
            isLoop[0] = !isLoop[0];
            if (mpRef[0] != null) {
                try { mpRef[0].setLooping(isLoop[0]); } catch (Throwable ignored) {}
            }
            btnLoop.setText(isLoop[0] ? "Loop: On" : "Loop: Off");
            setPillBg(act, btnLoop, isLoop[0] ? 0xDD15803D : 0xAA1E293B);
            flashOsd.accept(isLoop[0] ? "Repeat On" : "Repeat Off");
            bumpHud.run();
        });

        btnMute.setOnClickListener(v -> {
            isMuted[0] = !isMuted[0];
            if (mpRef[0] != null) {
                try { mpRef[0].setVolume(isMuted[0] ? 0f : 1f, isMuted[0] ? 0f : 1f); } catch (Throwable ignored) {}
            }
            btnMute.setText(isMuted[0] ? "Muted" : "Sound");
            setPillBg(act, btnMute, isMuted[0] ? 0xDDB91C1C : 0xAA1E293B);
            flashOsd.accept(isMuted[0] ? "Audio Muted" : "Audio On");
            bumpHud.run();
        });

        btnRot.setOnClickListener(v -> {
            isLand[0] = !isLand[0];
            try {
                act.setRequestedOrientation(isLand[0]
                    ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            } catch (Throwable ignored) {}
            h.postDelayed(applyScale, 350);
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
                    try { vv.seekTo(progress); } catch (Throwable ignored) {}
                }
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                draggingSeek[0] = false;
                bumpHud.run();
            }
        });

        // --- GESTURES (Tap, Double-Tap Seek, Brightness, Volume, Horizontal Seek) ---
        final AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        final GestureDetector gd = new GestureDetector(act, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (isLocked[0]) {
                    btnUnlock.setVisibility(View.VISIBLE);
                    h.removeCallbacks(hideUnlock);
                    h.postDelayed(hideUnlock, 2500);
                    return true;
                }
                if (hud.getVisibility() == View.VISIBLE) {
                    hud.setVisibility(View.GONE);
                } else {
                    bumpHud.run();
                }
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (isLocked[0]) return true;
                int w = Math.max(1, root.getWidth());
                int dur = Math.max(0, vv.getDuration());
                int cur = vv.getCurrentPosition();
                if (e.getX() < w / 2f) {
                    int np = Math.max(0, cur - 10000);
                    vv.seekTo(np);
                    flashOsd.accept("<< 10s (" + fmtTime(np) + ")");
                } else {
                    int np = Math.min(dur, cur + 10000);
                    vv.seekTo(np);
                    flashOsd.accept("10s >> (" + fmtTime(np) + ")");
                }
                return true;
            }
        });

        final float[] dX = {0f}, dY = {0f}, startBr = {0.5f};
        final int[] dragMode = {0}; // 0=none, 1=bright, 2=vol, 3=seek
        final int[] startVol = {0}, startPos = {0}, targetPos = {0};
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
                if (am != null) startVol[0] = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                startPos[0] = vv.getCurrentPosition();
                targetPos[0] = startPos[0];
            } else if (actEv == MotionEvent.ACTION_MOVE) {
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
                    flashOsd.accept("Brightness: " + Math.round(nb * 100) + "%");
                } else if (dragMode[0] == 2 && am != null) {
                    int maxV = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    int nv = Math.max(0, Math.min(maxV, startVol[0] - Math.round((dy / (ht * 0.65f)) * maxV)));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                    flashOsd.accept("Volume: " + Math.round((nv * 100f) / maxV) + "%");
                } else if (dragMode[0] == 3) {
                    int dur = Math.max(0, vv.getDuration());
                    int deltaMs = Math.round((dx / w) * 90000f);
                    targetPos[0] = Math.max(0, Math.min(dur, startPos[0] + deltaMs));
                    String sign = deltaMs >= 0 ? "+" : "-";
                    flashOsd.accept(fmtTime(targetPos[0]) + " (" + sign + (Math.abs(deltaMs) / 1000) + "s)");
                }
            } else if (actEv == MotionEvent.ACTION_UP || actEv == MotionEvent.ACTION_CANCEL) {
                if (dragMode[0] == 3) {
                    try { vv.seekTo(targetPos[0]); } catch (Throwable ignored) {}
                }
                dragMode[0] = 0;
            }
            return true;
        });

        // --- VIDEO SETUP ---
        vv.setVideoPath(file.getAbsolutePath());
        vv.setOnPreparedListener(mp -> {
            mpRef[0] = mp;
            try { mp.setLooping(isLoop[0]); } catch (Throwable ignored) {}
            int dur = mp.getDuration();
            if (dur > 0) {
                seek.setMax(dur);
                tvDur.setText(fmtTime(dur));
            }
            vv.start();
            btnPlay.setText("Pause");
            h.post(ticker);
            h.postDelayed(applyScale, 150);
            bumpHud.run();
        });
        vv.setOnCompletionListener(mp -> {
            if (!isLoop[0]) {
                btnPlay.setText("Play");
                hud.setVisibility(View.VISIBLE);
                h.removeCallbacks(hideHud);
            }
        });
        vv.setOnErrorListener((mp, what, extra) -> {
            Toast.makeText(act, "Video play nahi ho paya", Toast.LENGTH_SHORT).show();
            return true;
        });

        dlg.setOnDismissListener(d -> {
            closed[0] = true;
            h.removeCallbacksAndMessages(null);
            try { vv.stopPlayback(); } catch (Throwable ignored) {}
            try { act.setRequestedOrientation(origOrient); } catch (Throwable ignored) {}
        });

        dlg.setContentView(root);
        dlg.show();
    }
}
