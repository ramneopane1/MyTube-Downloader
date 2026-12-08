package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.Locale;

public class ProAudioPlayer {

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static String fmt(int ms) {
        if (ms < 0) ms = 0;
        int sec = ms / 1000;
        int m = sec / 60;
        int s = sec % 60;
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private static TextView pill(Context c, String txt, int bg, int ph, int pv, int sp) {
        TextView tv = new TextView(c);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(sp);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, ph), dp(c, pv), dp(c, ph), dp(c, pv));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 18));
        tv.setBackground(gd);
        return tv;
    }

    private static void setBg(Context c, TextView tv, int bg) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 18));
        tv.setBackground(gd);
    }

    public static void show(final Activity act, final File file, final String titleText, final Runnable onShare) {
        if (act == null || file == null || !file.exists()) return;

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(act, 18), dp(act, 20), dp(act, 18), dp(act, 18));
        GradientDrawable rbg = new GradientDrawable();
        rbg.setColor(0xFF0F172A);
        rbg.setCornerRadius(dp(act, 18));
        root.setBackground(rbg);

        // Music Art Badge
        TextView art = new TextView(act);
        art.setText("MP3");
        art.setTextColor(Color.WHITE);
        art.setTextSize(28);
        art.setTypeface(null, Typeface.BOLD);
        art.setGravity(Gravity.CENTER);
        GradientDrawable abg = new GradientDrawable();
        abg.setColor(0xFF1E3A8A);
        abg.setCornerRadius(dp(act, 48));
        art.setBackground(abg);
        root.addView(art, new LinearLayout.LayoutParams(dp(act, 96), dp(act, 96)));

        // Song Title
        TextView tvTitle = new TextView(act);
        tvTitle.setText(titleText != null ? titleText : file.getName());
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(15);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tlp.topMargin = dp(act, 14);
        root.addView(tvTitle, tlp);

        final TextView tvStatus = new TextView(act);
        tvStatus.setText("Loading audio...");
        tvStatus.setTextColor(0xFF94A3B8);
        tvStatus.setTextSize(12);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        stLp.topMargin = dp(act, 4);
        root.addView(tvStatus, stLp);

        // SeekBar Row
        LinearLayout seekRow = new LinearLayout(act);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        srLp.topMargin = dp(act, 14);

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
        root.addView(seekRow, srLp);

        // Main Controls (-10s | Play/Pause | +10s)
        LinearLayout ctrlRow = new LinearLayout(act);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        crLp.topMargin = dp(act, 16);

        TextView btnRew = pill(act, "-10s", 0xFF1E293B, 16, 11, 13);
        final TextView btnPlay = pill(act, "Pause", 0xFF2563EB, 26, 13, 15);
        TextView btnFwd = pill(act, "+10s", 0xFF1E293B, 16, 11, 13);

        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        mlp.leftMargin = dp(act, 14);
        mlp.rightMargin = dp(act, 14);
        ctrlRow.addView(btnRew);
        ctrlRow.addView(btnPlay, mlp);
        ctrlRow.addView(btnFwd);
        root.addView(ctrlRow, crLp);

        // Pro Tools Row (Speed | Loop | Sleep | Mute)
        LinearLayout toolsRow = new LinearLayout(act);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        trLp.topMargin = dp(act, 14);

        final TextView btnSpd = pill(act, "1.0x", 0xFF1E293B, 11, 8, 12);
        final TextView btnLoop = pill(act, "Loop: Off", 0xFF1E293B, 11, 8, 12);
        final TextView btnSleep = pill(act, "Timer: Off", 0xFF1E293B, 11, 8, 12);
        final TextView btnMute = pill(act, "Sound", 0xFF1E293B, 11, 8, 12);

        TextView[] tArr = {btnSpd, btnLoop, btnSleep, btnMute};
        for (int i = 0; i < tArr.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (i > 0) lp.leftMargin = dp(act, 6);
            toolsRow.addView(tArr[i], lp);
        }
        root.addView(toolsRow, trLp);

        // Bottom Row (Share + Band Karo)
        LinearLayout botRow = new LinearLayout(act);
        botRow.setOrientation(LinearLayout.HORIZONTAL);
        botRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        brLp.topMargin = dp(act, 16);

        if (onShare != null) {
            TextView btnShare = pill(act, "Share", 0xFF15803D, 18, 10, 13);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            slp.rightMargin = dp(act, 8);
            botRow.addView(btnShare, slp);
            btnShare.setOnClickListener(v -> {
                try { onShare.run(); } catch (Throwable ignored) {}
            });
        }
        TextView btnClose = pill(act, "Band Karo", 0xFF334155, 18, 10, 13);
        botRow.addView(btnClose, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(botRow, brLp);

        // --- PLAYER STATE ---
        final MediaPlayer mp = new MediaPlayer();
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] prepared = {false};
        final boolean[] dragging = {false};
        final boolean[] closed = {false};
        final boolean[] isLoop = {false};
        final boolean[] isMuted = {false};
        final float[] speeds = {0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        final int[] spdIdx = {1};
        final int[] sleepMins = {0, 10, 20, 30};
        final int[] sleepIdx = {0};

        final Runnable sleepStop = () -> {
            if (!closed[0] && prepared[0]) {
                try {
                    if (mp.isPlaying()) mp.pause();
                    btnPlay.setText("Play");
                    sleepIdx[0] = 0;
                    btnSleep.setText("Timer: Off");
                    setBg(act, btnSleep, 0xFF1E293B);
                    tvStatus.setText("Sleep timer paused");
                } catch (Throwable ignored) {}
            }
        };

        final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (closed[0]) return;
                if (prepared[0] && !dragging[0]) {
                    try {
                        int pos = mp.getCurrentPosition();
                        int dur = mp.getDuration();
                        if (dur > 0) {
                            seek.setMax(dur);
                            seek.setProgress(pos);
                            tvCur.setText(fmt(pos));
                            tvDur.setText(fmt(dur));
                        }
                        btnPlay.setText(mp.isPlaying() ? "Pause" : "Play");
                    } catch (Throwable ignored) {}
                }
                h.postDelayed(this, 250);
            }
        };

        btnClose.setOnClickListener(v -> dlg.dismiss());

        btnPlay.setOnClickListener(v -> {
            if (!prepared[0]) return;
            try {
                if (mp.isPlaying()) {
                    mp.pause();
                    btnPlay.setText("Play");
                    tvStatus.setText("Paused");
                } else {
                    mp.start();
                    btnPlay.setText("Pause");
                    tvStatus.setText("Playing");
                }
            } catch (Throwable ignored) {}
        });

        btnRew.setOnClickListener(v -> {
            if (!prepared[0]) return;
            try {
                int np = Math.max(0, mp.getCurrentPosition() - 10000);
                mp.seekTo(np);
                tvCur.setText(fmt(np));
            } catch (Throwable ignored) {}
        });

        btnFwd.setOnClickListener(v -> {
            if (!prepared[0]) return;
            try {
                int np = Math.min(mp.getDuration(), mp.getCurrentPosition() + 10000);
                mp.seekTo(np);
                tvCur.setText(fmt(np));
            } catch (Throwable ignored) {}
        });

        btnSpd.setOnClickListener(v -> {
            spdIdx[0] = (spdIdx[0] + 1) % speeds.length;
            float sp = speeds[spdIdx[0]];
            btnSpd.setText(sp + "x");
            setBg(act, btnSpd, sp == 1.0f ? 0xFF1E293B : 0xFFE65100);
            if (prepared[0] && Build.VERSION.SDK_INT >= 23) {
                try {
                    boolean wasP = mp.isPlaying();
                    PlaybackParams pp = mp.getPlaybackParams();
                    pp.setSpeed(sp);
                    mp.setPlaybackParams(pp);
                    if (!wasP) mp.pause();
                } catch (Throwable ignored) {}
            }
        });

        btnLoop.setOnClickListener(v -> {
            isLoop[0] = !isLoop[0];
            try { mp.setLooping(isLoop[0]); } catch (Throwable ignored) {}
            btnLoop.setText(isLoop[0] ? "Loop: On" : "Loop: Off");
            setBg(act, btnLoop, isLoop[0] ? 0xFF15803D : 0xFF1E293B);
        });

        btnSleep.setOnClickListener(v -> {
            h.removeCallbacks(sleepStop);
            sleepIdx[0] = (sleepIdx[0] + 1) % sleepMins.length;
            int mins = sleepMins[sleepIdx[0]];
            if (mins == 0) {
                btnSleep.setText("Timer: Off");
                setBg(act, btnSleep, 0xFF1E293B);
                Toast.makeText(act, "Sleep Timer band kar diya", Toast.LENGTH_SHORT).show();
            } else {
                btnSleep.setText(mins + "m");
                setBg(act, btnSleep, 0xFF7C3AED);
                h.postDelayed(sleepStop, mins * 60000L);
                Toast.makeText(act, mins + " minute baad audio pause ho jayega", Toast.LENGTH_SHORT).show();
            }
        });

        btnMute.setOnClickListener(v -> {
            isMuted[0] = !isMuted[0];
            try { mp.setVolume(isMuted[0] ? 0f : 1f, isMuted[0] ? 0f : 1f); } catch (Throwable ignored) {}
            btnMute.setText(isMuted[0] ? "Muted" : "Sound");
            setBg(act, btnMute, isMuted[0] ? 0xFFB91C1C : 0xFF1E293B);
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar sb) { dragging[0] = true; }
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser && prepared[0]) {
                    tvCur.setText(fmt(p));
                    try { mp.seekTo(p); } catch (Throwable ignored) {}
                }
            }
            @Override public void onStopTrackingTouch(SeekBar sb) { dragging[0] = false; }
        });

        try {
            mp.setDataSource(file.getAbsolutePath());
            mp.setOnPreparedListener(p -> {
                if (closed[0]) return;
                prepared[0] = true;
                int dur = p.getDuration();
                if (dur > 0) {
                    seek.setMax(dur);
                    tvDur.setText(fmt(dur));
                }
                p.start();
                btnPlay.setText("Pause");
                tvStatus.setText("Playing");
                h.post(ticker);
            });
            mp.setOnCompletionListener(p -> {
                if (!isLoop[0]) {
                    btnPlay.setText("Play");
                    tvStatus.setText("Finished");
                }
            });
            mp.setOnErrorListener((p, what, extra) -> {
                Toast.makeText(act, "Audio play nahi ho paya", Toast.LENGTH_SHORT).show();
                return true;
            });
            mp.prepareAsync();
        } catch (Throwable t) {
            Toast.makeText(act, "Audio error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }

        dlg.setOnDismissListener(d -> {
            closed[0] = true;
            h.removeCallbacksAndMessages(null);
            try { if (mp.isPlaying()) mp.stop(); } catch (Throwable ignored) {}
            try { mp.release(); } catch (Throwable ignored) {}
        });

        dlg.setContentView(root);
        if (dlg.getWindow() != null) {
            int sw = act.getResources().getDisplayMetrics().widthPixels;
            dlg.getWindow().setLayout((int) (sw * 0.92), ViewGroup.LayoutParams.WRAP_CONTENT);
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dlg.show();
    }
}
