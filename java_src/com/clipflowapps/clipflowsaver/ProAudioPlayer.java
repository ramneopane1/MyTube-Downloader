package com.clipflowapps.clipflowsaver;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.media.audiofx.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.lang.reflect.Method;
import java.util.*;

public class ProAudioPlayer {
    private static final String PREF = "mytube_audio_v94";
    private static final String CH_ID = "mytube_audio_bg_v94";
    private static final int NOTIF_ID = 4201;
    private static final String ACT_PREV = "com.clipflowapps.clipflowsaver.AUD_PREV";
    private static final String ACT_TOGGLE = "com.clipflowapps.clipflowsaver.AUD_TOGGLE";
    private static final String ACT_NEXT = "com.clipflowapps.clipflowsaver.AUD_NEXT";
    private static final String ACT_STOP = "com.clipflowapps.clipflowsaver.AUD_STOP";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Context appCtx;
    private static MediaPlayer mp;
    private static Equalizer eq;
    private static BassBoost bass;
    private static Virtualizer virt;
    private static LoudnessEnhancer loud;
    private static AudioManager audioMgr;
    private static Object focusReqObj;

    private static final List<File> queue = new ArrayList<>();
    private static int curIdx = 0;
    private static String curTitle = "";
    private static boolean prepared = false;
    private static boolean isPrivateMode = false;
    private static boolean receiverReg = false;
    private static boolean pausedByFocus = false;

    private static float speedVal = 1.0f;
    private static float pitchVal = 1.0f;
    private static int bassPct = 0;
    private static int virtPct = 0;
    private static boolean eqEnabled = true;
    private static boolean stableVol = false;
    private static boolean focusEnabled = true;
    private static boolean muted = false;
    private static boolean shuffleOn = false;
    private static int repeatMode = 0; // 0=Off, 1=All, 2=One
    private static int sleepMinsActive = 0;
    private static final int[] savedBands = new int[10];
    private static boolean prefsLoaded = false;

    private static Runnable uiRefreshCb;
    private static final Runnable sleepStopper = () -> {
        sleepMinsActive = 0;
        if (mp != null && prepared) {
            try { if (mp.isPlaying()) mp.pause(); } catch (Throwable ignored) {}
        }
        updateNotif();
        notifyUi();
    };

    private static final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (!focusEnabled || mp == null || !prepared) return;
        try {
            if (change == AudioManager.AUDIOFOCUS_LOSS) {
                pausedByFocus = false;
                if (mp.isPlaying()) mp.pause();
                updateNotif(); notifyUi();
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (mp.isPlaying()) { pausedByFocus = true; mp.pause(); updateNotif(); notifyUi(); }
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                if (!muted) mp.setVolume(0.25f, 0.25f);
            } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                mp.setVolume(muted ? 0f : 1f, muted ? 0f : 1f);
                if (pausedByFocus) { pausedByFocus = false; mp.start(); updateNotif(); notifyUi(); }
            }
        } catch (Throwable ignored) {}
    };

    private static final BroadcastReceiver notifReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i == null || i.getAction() == null) return;
            String a = i.getAction();
            if (ACT_TOGGLE.equals(a)) togglePlay();
            else if (ACT_NEXT.equals(a)) playNext(true);
            else if (ACT_PREV.equals(a)) playPrev();
            else if (ACT_STOP.equals(a)) stopEngine();
        }
    };

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static String fmt(int ms) {
        if (ms < 0) ms = 0;
        int sec = ms / 1000;
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    private static TextView pill(Context c, String txt, int bg, int ph, int pv, int sp) {
        TextView tv = new TextView(c);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(sp);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, ph), dp(c, pv), dp(c, ph), dp(c, pv));
        setBg(c, tv, bg);
        return tv;
    }

    private static void setBg(Context c, TextView tv, int bg) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 18));
        tv.setBackground(gd);
    }

    private static void ensureInit(Context c) {
        if (appCtx == null && c != null) appCtx = c.getApplicationContext();
        if (audioMgr == null && appCtx != null) {
            audioMgr = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
        }
        if (!prefsLoaded && appCtx != null) {
            prefsLoaded = true;
            SharedPreferences sp = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            speedVal = sp.getFloat("spd", 1.0f);
            pitchVal = sp.getFloat("pit", 1.0f);
            bassPct = sp.getInt("bass", 0);
            virtPct = sp.getInt("virt", 0);
            eqEnabled = sp.getBoolean("eq_on", true);
            stableVol = sp.getBoolean("stable", false);
            focusEnabled = sp.getBoolean("focus", true);
            shuffleOn = sp.getBoolean("shuf", false);
            repeatMode = sp.getInt("rep", 0);
            for (int i = 0; i < savedBands.length; i++) savedBands[i] = sp.getInt("b" + i, 0);
        }
        if (!receiverReg && appCtx != null) {
            receiverReg = true;
            IntentFilter f = new IntentFilter();
            f.addAction(ACT_PREV); f.addAction(ACT_TOGGLE);
            f.addAction(ACT_NEXT); f.addAction(ACT_STOP);
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    Method m = Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class, int.class);
                    m.invoke(appCtx, notifReceiver, f, 4); // RECEIVER_NOT_EXPORTED
                } else {
                    appCtx.registerReceiver(notifReceiver, f);
                }
            } catch (Throwable t) {
                try { appCtx.registerReceiver(notifReceiver, f); } catch (Throwable ignored) {}
            }
        }
    }

    private static void savePrefs() {
        if (appCtx == null) return;
        SharedPreferences.Editor ed = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        ed.putFloat("spd", speedVal).putFloat("pit", pitchVal)
          .putInt("bass", bassPct).putInt("virt", virtPct)
          .putBoolean("eq_on", eqEnabled).putBoolean("stable", stableVol)
          .putBoolean("focus", focusEnabled).putBoolean("shuf", shuffleOn)
          .putInt("rep", repeatMode);
        for (int i = 0; i < savedBands.length; i++) ed.putInt("b" + i, savedBands[i]);
        ed.apply();
    }

    private static boolean isAudioFile(String name) {
        if (name == null) return false;
        String l = name.toLowerCase(Locale.US);
        return l.endsWith(".mp3") || l.endsWith(".m4a") || l.endsWith(".aac")
            || l.endsWith(".opus") || l.endsWith(".wav") || l.endsWith(".ogg") || l.endsWith(".flac");
    }

    private static void buildQueue(File target, boolean priv) {
        queue.clear();
        isPrivateMode = priv;
        if (priv || target == null) {
            if (target != null) queue.add(target);
            curIdx = 0;
            return;
        }
        LinkedHashMap<String, File> map = new LinkedHashMap<>();
        List<File> dirs = new ArrayList<>();
        if (target.getParentFile() != null) dirs.add(target.getParentFile());
        File mtMp3 = new File("/sdcard/Download/MyTube/MP3");
        if (mtMp3.isDirectory()) dirs.add(mtMp3);
        for (File d : dirs) {
            File[] fs = d.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                if (f.isFile() && f.length() > 1000 && isAudioFile(f.getName())) {
                    map.put(f.getAbsolutePath(), f);
                }
            }
        }
        map.put(target.getAbsolutePath(), target);
        queue.addAll(map.values());
        Collections.sort(queue, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        curIdx = 0;
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).getAbsolutePath().equals(target.getAbsolutePath())) { curIdx = i; break; }
        }
    }

    private static void requestFocus() {
        if (!focusEnabled || audioMgr == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                AudioAttributes aa = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
                AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(aa).setOnAudioFocusChangeListener(focusListener).build();
                focusReqObj = req;
                audioMgr.requestAudioFocus(req);
            } else {
                audioMgr.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (Throwable ignored) {}
    }

    private static void abandonFocus() {
        if (audioMgr == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && focusReqObj instanceof AudioFocusRequest) {
                audioMgr.abandonAudioFocusRequest((AudioFocusRequest) focusReqObj);
            } else {
                audioMgr.abandonAudioFocus(focusListener);
            }
        } catch (Throwable ignored) {}
    }

    private static void releaseEffects() {
        try { if (eq != null) eq.release(); } catch (Throwable ignored) {} eq = null;
        try { if (bass != null) bass.release(); } catch (Throwable ignored) {} bass = null;
        try { if (virt != null) virt.release(); } catch (Throwable ignored) {} virt = null;
        try { if (loud != null) loud.release(); } catch (Throwable ignored) {} loud = null;
    }

    private static void attachEffects(int sid) {
        releaseEffects();
        if (sid == 0) return;
        try {
            eq = new Equalizer(0, sid);
            eq.setEnabled(eqEnabled);
            short nb = eq.getNumberOfBands();
            short[] rng = eq.getBandLevelRange();
            for (short b = 0; b < nb && b < savedBands.length; b++) {
                short lv = (short) Math.max(rng[0], Math.min(rng[1], savedBands[b]));
                eq.setBandLevel(b, lv);
            }
        } catch (Throwable ignored) { eq = null; }
        try {
            bass = new BassBoost(0, sid);
            bass.setStrength((short) (bassPct * 10));
            bass.setEnabled(bassPct > 0);
        } catch (Throwable ignored) { bass = null; }
        try {
            virt = new Virtualizer(0, sid);
            virt.setStrength((short) (virtPct * 10));
            virt.setEnabled(virtPct > 0);
        } catch (Throwable ignored) { virt = null; }
        if (Build.VERSION.SDK_INT >= 19) {
            try {
                loud = new LoudnessEnhancer(sid);
                loud.setTargetGain(450);
                loud.setEnabled(stableVol);
            } catch (Throwable ignored) { loud = null; }
        }
    }

    private static void applySpeedPitch() {
        if (mp == null || !prepared || Build.VERSION.SDK_INT < 23) return;
        try {
            boolean wp = mp.isPlaying();
            PlaybackParams pp = mp.getPlaybackParams();
            pp.setSpeed(speedVal);
            pp.setPitch(pitchVal);
            mp.setPlaybackParams(pp);
            if (!wp) mp.pause();
        } catch (Throwable ignored) {}
    }

    private static void playAt(int idx, String overrideTitle) {
        if (queue.isEmpty()) return;
        if (idx < 0) idx = queue.size() - 1;
        if (idx >= queue.size()) idx = 0;
        curIdx = idx;
        File f = queue.get(curIdx);
        curTitle = (overrideTitle != null && !overrideTitle.isEmpty()) ? overrideTitle : f.getName();

        prepared = false;
        pausedByFocus = false;
        releaseEffects();
        if (mp != null) {
            try { if (mp.isPlaying()) mp.stop(); } catch (Throwable ignored) {}
            try { mp.release(); } catch (Throwable ignored) {}
            mp = null;
        }
        mp = new MediaPlayer();
        try {
            if (appCtx != null) mp.setWakeMode(appCtx, PowerManager.PARTIAL_WAKE_LOCK);
        } catch (Throwable ignored) {}
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            } else {
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }
            mp.setDataSource(f.getAbsolutePath());
            mp.setOnPreparedListener(p -> {
                prepared = true;
                requestFocus();
                try { p.setVolume(muted ? 0f : 1f, muted ? 0f : 1f); } catch (Throwable ignored) {}
                try { p.setLooping(repeatMode == 2); } catch (Throwable ignored) {}
                attachEffects(p.getAudioSessionId());
                p.start();
                applySpeedPitch();
                updateNotif();
                notifyUi();
            });
            mp.setOnCompletionListener(p -> {
                if (repeatMode == 2) return;
                if (queue.size() > 1 && (shuffleOn || repeatMode == 1 || curIdx < queue.size() - 1)) {
                    playNext(false);
                } else {
                    updateNotif(); notifyUi();
                }
            });
            mp.setOnErrorListener((p, w, e) -> {
                if (appCtx != null) Toast.makeText(appCtx, "Audio play nahi ho paya", Toast.LENGTH_SHORT).show();
                return true;
            });
            mp.prepareAsync();
            notifyUi();
        } catch (Throwable t) {
            if (appCtx != null) Toast.makeText(appCtx, "Audio error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static void togglePlay() {
        if (mp == null || !prepared) return;
        try {
            if (mp.isPlaying()) {
                mp.pause();
                pausedByFocus = false;
            } else {
                requestFocus();
                mp.start();
                applySpeedPitch();
            }
            updateNotif(); notifyUi();
        } catch (Throwable ignored) {}
    }

    private static void playNext(boolean userInitiated) {
        if (queue.isEmpty()) return;
        if (queue.size() == 1) {
            if (mp != null && prepared) { mp.seekTo(0); mp.start(); updateNotif(); notifyUi(); }
            return;
        }
        int next;
        if (shuffleOn) {
            next = new Random().nextInt(queue.size());
            if (next == curIdx) next = (curIdx + 1) % queue.size();
        } else {
            next = (curIdx + 1) % queue.size();
        }
        playAt(next, null);
    }

    private static void playPrev() {
        if (queue.isEmpty()) return;
        try {
            if (mp != null && prepared && mp.getCurrentPosition() > 3500) {
                mp.seekTo(0); notifyUi(); return;
            }
        } catch (Throwable ignored) {}
        playAt((curIdx - 1 + queue.size()) % queue.size(), null);
    }

    public static void stopEngine() {
        MAIN.removeCallbacks(sleepStopper);
        sleepMinsActive = 0;
        prepared = false;
        releaseEffects();
        if (mp != null) {
            try { if (mp.isPlaying()) mp.stop(); } catch (Throwable ignored) {}
            try { mp.release(); } catch (Throwable ignored) {}
            mp = null;
        }
        abandonFocus();
        cancelNotif();
        notifyUi();
    }

    private static PendingIntent actionPi(String action, int reqCode) {
        Intent it = new Intent(action);
        it.setPackage(appCtx.getPackageName());
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(appCtx, reqCode, it, fl);
    }

    private static void updateNotif() {
        if (appCtx == null || mp == null) return;
        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CH_ID, "Audio Player", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            boolean playing = prepared && mp.isPlaying();
            String nTitle = isPrivateMode ? "Private Audio" : (curTitle.isEmpty() ? "MyTube Audio" : curTitle);
            String nSub = (playing ? "Playing" : "Paused") + (queue.size() > 1 ? (" • " + (curIdx + 1) + "/" + queue.size()) : "");

            Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(appCtx, CH_ID)
                : new Notification.Builder(appCtx);
            int icon = android.R.drawable.ic_media_play;
            try { int ai = appCtx.getApplicationInfo().icon; if (ai != 0) icon = ai; } catch (Throwable ignored) {}

            nb.setContentTitle(nTitle).setContentText(nSub)
              .setSmallIcon(icon).setOngoing(playing).setOnlyAlertOnce(true)
              .setDeleteIntent(actionPi(ACT_STOP, 404));

            Intent li = appCtx.getPackageManager().getLaunchIntentForPackage(appCtx.getPackageName());
            if (li != null) {
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
                nb.setContentIntent(PendingIntent.getActivity(appCtx, 400, li, fl));
            }
            if (queue.size() > 1) {
                nb.addAction(0, "Prev", actionPi(ACT_PREV, 401));
                nb.addAction(0, playing ? "Pause" : "Play", actionPi(ACT_TOGGLE, 402));
                nb.addAction(0, "Next", actionPi(ACT_NEXT, 403));
            } else {
                nb.addAction(0, playing ? "Pause" : "Play", actionPi(ACT_TOGGLE, 402));
                nb.addAction(0, "Stop", actionPi(ACT_STOP, 404));
            }
            nm.notify(NOTIF_ID, nb.build());
        } catch (Throwable ignored) {}
    }

    private static void cancelNotif() {
        if (appCtx == null) return;
        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
        } catch (Throwable ignored) {}
    }

    private static void notifyUi() {
        Runnable r = uiRefreshCb;
        if (r != null) MAIN.post(r);
    }

    public static void show(final Activity act, final File file, final String titleText, final Runnable onShare) {
        if (act == null || file == null || !file.exists()) return;
        ensureInit(act);

        boolean samePlaying = (mp != null && !queue.isEmpty() && curIdx < queue.size()
            && queue.get(curIdx).getAbsolutePath().equals(file.getAbsolutePath()));
        if (!samePlaying) {
            buildQueue(file, onShare == null);
            playAt(curIdx, titleText);
        }

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(act, 14), dp(act, 14), dp(act, 14), dp(act, 12));
        GradientDrawable rbg = new GradientDrawable();
        rbg.setColor(0xFF121212);
        rbg.setCornerRadius(dp(act, 18));
        root.setBackground(rbg);

        // Top Bar: Background | Title Badge | Timer | Stop
        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView btnBg = pill(act, "v Background", 0xFF262626, 10, 6, 11);
        TextView tvTrackNum = new TextView(act);
        tvTrackNum.setTextColor(0xFFF97316);
        tvTrackNum.setTextSize(12);
        tvTrackNum.setTypeface(null, Typeface.BOLD);
        tvTrackNum.setGravity(Gravity.CENTER);
        final TextView btnSleep = pill(act, sleepMinsActive > 0 ? (sleepMinsActive + "m") : "Timer", sleepMinsActive > 0 ? 0xFFF97316 : 0xFF262626, 10, 6, 11);
        TextView btnStop = pill(act, "Stop", 0xFFB91C1C, 10, 6, 11);
        top.addView(btnBg);
        top.addView(tvTrackNum, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(btnSleep);
        LinearLayout.LayoutParams stpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stpLp.leftMargin = dp(act, 6);
        top.addView(btnStop, stpLp);
        root.addView(top);

        // Header: Orange Art + Song Title + Status
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(act, 10);

        TextView art = new TextView(act);
        art.setText("♫");
        art.setTextColor(Color.WHITE);
        art.setTextSize(26);
        art.setGravity(Gravity.CENTER);
        GradientDrawable abg = new GradientDrawable();
        abg.setColor(0xFFEA580C);
        abg.setCornerRadius(dp(act, 14));
        art.setBackground(abg);
        head.addView(art, new LinearLayout.LayoutParams(dp(act, 56), dp(act, 56)));

        LinearLayout tBox = new LinearLayout(act);
        tBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tblp.leftMargin = dp(act, 10);

        final TextView tvTitle = new TextView(act);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        tBox.addView(tvTitle);

        final TextView tvMeta = new TextView(act);
        tvMeta.setTextColor(0xFFA3A3A3);
        tvMeta.setTextSize(11);
        tBox.addView(tvMeta);
        head.addView(tBox, tblp);

        if (onShare != null) {
            TextView btnShare = pill(act, "Share", 0xFF15803D, 10, 6, 11);
            btnShare.setOnClickListener(v -> { try { onShare.run(); } catch (Throwable ignored) {} });
            head.addView(btnShare);
        }
        root.addView(head, hlp);

        // SeekBar Row
        LinearLayout skRow = new LinearLayout(act);
        skRow.setOrientation(LinearLayout.HORIZONTAL);
        skRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srlp.topMargin = dp(act, 10);
        final TextView tvCur = new TextView(act); tvCur.setText("00:00"); tvCur.setTextColor(Color.WHITE); tvCur.setTextSize(11);
        final SeekBar seek = new SeekBar(act);
        final TextView tvDur = new TextView(act); tvDur.setText("00:00"); tvDur.setTextColor(0xFFA3A3A3); tvDur.setTextSize(11);
        skRow.addView(tvCur);
        LinearLayout.LayoutParams sklp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sklp.leftMargin = dp(act, 4); sklp.rightMargin = dp(act, 4);
        skRow.addView(seek, sklp);
        skRow.addView(tvDur);
        root.addView(skRow, srlp);

        // Transport Row: Shuffle | Prev | Play/Pause | Next | Repeat
        LinearLayout tr = new LinearLayout(act);
        tr.setOrientation(LinearLayout.HORIZONTAL);
        tr.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trlp.topMargin = dp(act, 8);
        final TextView btnShuf = pill(act, "Shuf", shuffleOn ? 0xFFF97316 : 0xFF262626, 10, 9, 11);
        TextView btnPrev = pill(act, "|<", 0xFF262626, 14, 9, 13);
        final TextView btnPlay = pill(act, "Pause", 0xFFF97316, 22, 11, 14);
        TextView btnNext = pill(act, ">|", 0xFF262626, 14, 9, 13);
        final TextView btnRep = pill(act, repeatMode == 2 ? "Rep 1" : (repeatMode == 1 ? "Rep All" : "Rep"), repeatMode > 0 ? 0xFFF97316 : 0xFF262626, 10, 9, 11);
        TextView[] trBtns = {btnShuf, btnPrev, btnPlay, btnNext, btnRep};
        for (int i = 0; i < trBtns.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) p.leftMargin = dp(act, 7);
            tr.addView(trBtns[i], p);
        }
        root.addView(tr, trlp);

        // Mode Tabs: Up Next | EQ & Bass | Speed/Pitch | Audio FX
        LinearLayout tabs = new LinearLayout(act);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = dp(act, 10);
        final TextView tabQ = pill(act, "Up Next", 0xFFF97316, 10, 7, 11);
        final TextView tabEq = pill(act, "EQ & Bass", 0xFF262626, 10, 7, 11);
        final TextView tabSp = pill(act, "Speed/Pitch", 0xFF262626, 10, 7, 11);
        final TextView btnMute = pill(act, muted ? "Muted" : "Sound", muted ? 0xFFB91C1C : 0xFF262626, 10, 7, 11);
        TextView[] tabArr = {tabQ, tabEq, tabSp, btnMute};
        for (int i = 0; i < tabArr.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) p.leftMargin = dp(act, 6);
            tabs.addView(tabArr[i], p);
        }
        root.addView(tabs, tLp);

        // Dynamic Content Area (Queue / Equalizer / Speed+Pitch+Stable+Focus)
        final FrameLayout panel = new FrameLayout(act);
        LinearLayout.LayoutParams pnlLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        pnlLp.topMargin = dp(act, 10);
        root.addView(panel, pnlLp);

        // --- PANEL 1: UP NEXT QUEUE ---
        final ListView lvQ = new ListView(act);
        lvQ.setDividerHeight(dp(act, 4));
        lvQ.setDivider(new ColorDrawable(0xFF121212));
        final BaseAdapter qAdapter = new BaseAdapter() {
            @Override public int getCount() { return queue.size(); }
            @Override public Object getItem(int i) { return queue.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup parent) {
                File f = queue.get(i);
                boolean active = (i == curIdx);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(act, 10), dp(act, 9), dp(act, 10), dp(act, 9));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(active ? 0xFF2A180D : 0xFF1E1E1E);
                bg.setCornerRadius(dp(act, 10));
                if (active) bg.setStroke(dp(act, 1), 0xFFF97316);
                row.setBackground(bg);

                TextView num = new TextView(act);
                num.setText(active ? "▶" : String.valueOf(i + 1));
                num.setTextColor(active ? 0xFFF97316 : 0xFF737373);
                num.setTextSize(12);
                num.setWidth(dp(act, 26));
                row.addView(num);

                TextView nm = new TextView(act);
                nm.setText(f.getName());
                nm.setTextColor(active ? 0xFFF97316 : Color.WHITE);
                nm.setTextSize(12);
                nm.setMaxLines(1);
                nm.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                return row;
            }
        };
        lvQ.setAdapter(qAdapter);
        lvQ.setOnItemClickListener((p, v, pos, id) -> playAt(pos, null));
        panel.addView(lvQ);

        // --- PANEL 2: EQUALIZER + BASS BOOST + VIRTUALIZER ---
        final ScrollView svEq = new ScrollView(act);
        svEq.setVisibility(View.GONE);
        final LinearLayout eqBox = new LinearLayout(act);
        eqBox.setOrientation(LinearLayout.VERTICAL);
        eqBox.setPadding(dp(act, 4), dp(act, 4), dp(act, 4), dp(act, 4));
        svEq.addView(eqBox);
        panel.addView(svEq);

        final Runnable buildEqUi = () -> {
            eqBox.removeAllViews();
            LinearLayout topEq = new LinearLayout(act);
            topEq.setOrientation(LinearLayout.HORIZONTAL);
            topEq.setGravity(Gravity.CENTER_VERTICAL);
            TextView lbEq = new TextView(act);
            lbEq.setText("Equalizer & Bass");
            lbEq.setTextColor(Color.WHITE); lbEq.setTextSize(13); lbEq.setTypeface(null, Typeface.BOLD);
            final TextView btnEqTog = pill(act, eqEnabled ? "EQ: ON" : "EQ: OFF", eqEnabled ? 0xFFF97316 : 0xFF262626, 10, 5, 11);
            TextView btnEqReset = pill(act, "Reset", 0xFF334155, 10, 5, 11);
            topEq.addView(lbEq, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            topEq.addView(btnEqTog);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rl.leftMargin = dp(act, 6);
            topEq.addView(btnEqReset, rl);
            eqBox.addView(topEq);

            btnEqTog.setOnClickListener(v -> {
                eqEnabled = !eqEnabled;
                if (eq != null) { try { eq.setEnabled(eqEnabled); } catch (Throwable ignored) {} }
                btnEqTog.setText(eqEnabled ? "EQ: ON" : "EQ: OFF");
                setBg(act, btnEqTog, eqEnabled ? 0xFFF97316 : 0xFF262626);
                savePrefs();
            });

            // Presets row
            if (eq != null) {
                try {
                    short np = eq.getNumberOfPresets();
                    if (np > 0) {
                        HorizontalScrollView hsv = new HorizontalScrollView(act);
                        hsv.setHorizontalScrollBarEnabled(false);
                        LinearLayout prow = new LinearLayout(act);
                        prow.setOrientation(LinearLayout.HORIZONTAL);
                        prow.setPadding(0, dp(act, 8), 0, dp(act, 6));
                        for (short pIdx = 0; pIdx < np; pIdx++) {
                            final short fp = pIdx;
                            TextView pb = pill(act, eq.getPresetName(fp), 0xFF262626, 10, 5, 11);
                            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            if (pIdx > 0) plp.leftMargin = dp(act, 6);
                            pb.setOnClickListener(v -> {
                                try {
                                    eq.usePreset(fp);
                                    short nb = eq.getNumberOfBands();
                                    for (short b = 0; b < nb && b < savedBands.length; b++) savedBands[b] = eq.getBandLevel(b);
                                    savePrefs();
                                    Toast.makeText(act, "Preset: " + eq.getPresetName(fp), Toast.LENGTH_SHORT).show();
                                    notifyUi();
                                } catch (Throwable ignored) {}
                            });
                            prow.addView(pb, plp);
                        }
                        hsv.addView(prow);
                        eqBox.addView(hsv);
                    }
                    // Frequency Bands
                    short nb = eq.getNumberOfBands();
                    final short[] rng = eq.getBandLevelRange();
                    final int span = Math.max(1, rng[1] - rng[0]);
                    for (short b = 0; b < nb && b < savedBands.length; b++) {
                        final short fb = b;
                        int hz = eq.getCenterFreq(fb) / 1000;
                        String fLbl = hz >= 1000 ? String.format(Locale.US, "%.1fkHz", hz / 1000f) : (hz + "Hz");
                        LinearLayout brow = new LinearLayout(act);
                        brow.setOrientation(LinearLayout.HORIZONTAL);
                        brow.setGravity(Gravity.CENTER_VERTICAL);
                        brow.setPadding(0, dp(act, 3), 0, dp(act, 3));
                        TextView fl = new TextView(act);
                        fl.setText(fLbl); fl.setTextColor(0xFFD4D4D4); fl.setTextSize(11); fl.setWidth(dp(act, 52));
                        SeekBar bsb = new SeekBar(act);
                        bsb.setMax(span);
                        bsb.setProgress(Math.max(0, Math.min(span, eq.getBandLevel(fb) - rng[0])));
                        final TextView dbv = new TextView(act);
                        dbv.setText((eq.getBandLevel(fb) / 100) + "dB");
                        dbv.setTextColor(0xFFF97316); dbv.setTextSize(11); dbv.setWidth(dp(act, 40));
                        bsb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                            @Override public void onStartTrackingTouch(SeekBar s) {}
                            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
                            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                                if (!u || eq == null) return;
                                short lv = (short) (rng[0] + pr);
                                savedBands[fb] = lv;
                                dbv.setText((lv / 100) + "dB");
                                try { eq.setBandLevel(fb, lv); } catch (Throwable ignored) {}
                            }
                        });
                        brow.addView(fl);
                        brow.addView(bsb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                        brow.addView(dbv);
                        eqBox.addView(brow);
                    }
                } catch (Throwable ignored) {}
            } else {
                TextView na = new TextView(act);
                na.setText("Audio start hone ke baad Equalizer bands load honge.");
                na.setTextColor(0xFFA3A3A3); na.setTextSize(11);
                na.setPadding(0, dp(act, 8), 0, dp(act, 8));
                eqBox.addView(na);
            }

            // Bass Boost Slider
            LinearLayout bRow = new LinearLayout(act);
            bRow.setOrientation(LinearLayout.HORIZONTAL); bRow.setGravity(Gravity.CENTER_VERTICAL);
            bRow.setPadding(0, dp(act, 8), 0, dp(act, 4));
            TextView bLbl = new TextView(act); bLbl.setText("Bass"); bLbl.setTextColor(Color.WHITE); bLbl.setTextSize(12); bLbl.setWidth(dp(act, 52));
            SeekBar bSeek = new SeekBar(act); bSeek.setMax(100); bSeek.setProgress(bassPct);
            final TextView bVal = new TextView(act); bVal.setText(bassPct + "%"); bVal.setTextColor(0xFFF97316); bVal.setTextSize(11); bVal.setWidth(dp(act, 40));
            bSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar s) {}
                @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
                @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                    if (!u) return;
                    bassPct = pr; bVal.setText(pr + "%");
                    if (bass != null) { try { bass.setEnabled(pr > 0); bass.setStrength((short) (pr * 10)); } catch (Throwable ignored) {} }
                }
            });
            bRow.addView(bLbl); bRow.addView(bSeek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); bRow.addView(bVal);
            eqBox.addView(bRow);

            // Virtualizer Slider
            LinearLayout vRow = new LinearLayout(act);
            vRow.setOrientation(LinearLayout.HORIZONTAL); vRow.setGravity(Gravity.CENTER_VERTICAL);
            vRow.setPadding(0, dp(act, 4), 0, dp(act, 4));
            TextView vLbl = new TextView(act); vLbl.setText("3D Virt"); vLbl.setTextColor(Color.WHITE); vLbl.setTextSize(12); vLbl.setWidth(dp(act, 52));
            SeekBar vSeek = new SeekBar(act); vSeek.setMax(100); vSeek.setProgress(virtPct);
            final TextView vVal = new TextView(act); vVal.setText(virtPct + "%"); vVal.setTextColor(0xFFF97316); vVal.setTextSize(11); vVal.setWidth(dp(act, 40));
            vSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar s) {}
                @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
                @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                    if (!u) return;
                    virtPct = pr; vVal.setText(pr + "%");
                    if (virt != null) { try { virt.setEnabled(pr > 0); virt.setStrength((short) (pr * 10)); } catch (Throwable ignored) {} }
                }
            });
            vRow.addView(vLbl); vRow.addView(vSeek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); vRow.addView(vVal);
            eqBox.addView(vRow);

            btnEqReset.setOnClickListener(v -> {
                Arrays.fill(savedBands, 0);
                bassPct = 0; virtPct = 0;
                if (eq != null) {
                    try { for (short b = 0; b < eq.getNumberOfBands(); b++) eq.setBandLevel(b, (short) 0); } catch (Throwable ignored) {}
                }
                if (bass != null) { try { bass.setStrength((short) 0); bass.setEnabled(false); } catch (Throwable ignored) {} }
                if (virt != null) { try { virt.setStrength((short) 0); virt.setEnabled(false); } catch (Throwable ignored) {} }
                savePrefs();
                Toast.makeText(act, "EQ & Bass Reset", Toast.LENGTH_SHORT).show();
                notifyUi();
            });
        };

        // --- PANEL 3: SPEED, PITCH, STABLE VOLUME & AUDIO FOCUS ---
        final ScrollView svSp = new ScrollView(act);
        svSp.setVisibility(View.GONE);
        LinearLayout spBox = new LinearLayout(act);
        spBox.setOrientation(LinearLayout.VERTICAL);
        spBox.setPadding(dp(act, 6), dp(act, 6), dp(act, 6), dp(act, 6));

        // Speed slider (0.50x .. 2.00x -> 0..30 step 0.05)
        final TextView tvSpd = new TextView(act);
        tvSpd.setText(String.format(Locale.US, "Playback Speed: %.2fx", speedVal));
        tvSpd.setTextColor(Color.WHITE); tvSpd.setTextSize(13);
        final SeekBar skSpd = new SeekBar(act); skSpd.setMax(30); skSpd.setProgress(Math.round((speedVal - 0.5f) / 0.05f));
        skSpd.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                speedVal = 0.5f + pr * 0.05f;
                tvSpd.setText(String.format(Locale.US, "Playback Speed: %.2fx", speedVal));
                applySpeedPitch();
            }
        });
        spBox.addView(tvSpd); spBox.addView(skSpd);

        // Pitch slider (0.50x .. 2.00x -> 0..30 step 0.05)
        final TextView tvPit = new TextView(act);
        tvPit.setText(String.format(Locale.US, "Audio Pitch: %.2fx", pitchVal));
        tvPit.setTextColor(Color.WHITE); tvPit.setTextSize(13);
        tvPit.setPadding(0, dp(act, 10), 0, 0);
        final SeekBar skPit = new SeekBar(act); skPit.setMax(30); skPit.setProgress(Math.round((pitchVal - 0.5f) / 0.05f));
        skPit.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                pitchVal = 0.5f + pr * 0.05f;
                tvPit.setText(String.format(Locale.US, "Audio Pitch: %.2fx", pitchVal));
                applySpeedPitch();
            }
        });
        spBox.addView(tvPit); spBox.addView(skPit);

        TextView btnResetSp = pill(act, "Reset Speed & Pitch (1.0x)", 0xFF262626, 12, 8, 12);
        LinearLayout.LayoutParams rslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rslp.topMargin = dp(act, 8);
        btnResetSp.setOnClickListener(v -> {
            speedVal = 1.0f; pitchVal = 1.0f;
            skSpd.setProgress(10); skPit.setProgress(10);
            tvSpd.setText("Playback Speed: 1.00x"); tvPit.setText("Audio Pitch: 1.00x");
            applySpeedPitch(); savePrefs();
        });
        spBox.addView(btnResetSp, rslp);

        // Stable Volume & Audio Focus Toggles
        LinearLayout fxRow = new LinearLayout(act);
        fxRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams fxlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fxlp.topMargin = dp(act, 14);

        final TextView btnStable = pill(act, stableVol ? "Stable Vol: ON" : "Stable Vol: OFF", stableVol ? 0xFFF97316 : 0xFF262626, 12, 10, 12);
        final TextView btnFocus = pill(act, focusEnabled ? "Audio Focus: ON" : "Audio Focus: OFF", focusEnabled ? 0xFF15803D : 0xFF262626, 12, 10, 12);
        btnStable.setOnClickListener(v -> {
            stableVol = !stableVol;
            if (loud != null) { try { loud.setEnabled(stableVol); } catch (Throwable ignored) {} }
            btnStable.setText(stableVol ? "Stable Vol: ON" : "Stable Vol: OFF");
            setBg(act, btnStable, stableVol ? 0xFFF97316 : 0xFF262626);
            savePrefs();
        });
        btnFocus.setOnClickListener(v -> {
            focusEnabled = !focusEnabled;
            if (focusEnabled) requestFocus(); else abandonFocus();
            btnFocus.setText(focusEnabled ? "Audio Focus: ON" : "Audio Focus: OFF");
            setBg(act, btnFocus, focusEnabled ? 0xFF15803D : 0xFF262626);
            savePrefs();
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1.rightMargin = dp(act, 6);
        fxRow.addView(btnStable, b1);
        fxRow.addView(btnFocus, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        spBox.addView(fxRow, fxlp);

        svSp.addView(spBox);
        panel.addView(svSp);

        // Tab Switching
        final int[] curTab = {0};
        final Runnable applyTab = () -> {
            lvQ.setVisibility(curTab[0] == 0 ? View.VISIBLE : View.GONE);
            svEq.setVisibility(curTab[0] == 1 ? View.VISIBLE : View.GONE);
            svSp.setVisibility(curTab[0] == 2 ? View.VISIBLE : View.GONE);
            setBg(act, tabQ, curTab[0] == 0 ? 0xFFF97316 : 0xFF262626);
            setBg(act, tabEq, curTab[0] == 1 ? 0xFFF97316 : 0xFF262626);
            setBg(act, tabSp, curTab[0] == 2 ? 0xFFF97316 : 0xFF262626);
            if (curTab[0] == 1) buildEqUi.run();
        };
        tabQ.setOnClickListener(v -> { curTab[0] = 0; applyTab.run(); });
        tabEq.setOnClickListener(v -> { curTab[0] = 1; applyTab.run(); });
        tabSp.setOnClickListener(v -> { curTab[0] = 2; applyTab.run(); });

        // Button Actions
        btnBg.setOnClickListener(v -> {
            dlg.dismiss();
            Toast.makeText(act, "Background mein chal raha hai — notification se control karein", Toast.LENGTH_SHORT).show();
        });
        btnStop.setOnClickListener(v -> { stopEngine(); dlg.dismiss(); });
        btnPlay.setOnClickListener(v -> togglePlay());
        btnPrev.setOnClickListener(v -> playPrev());
        btnNext.setOnClickListener(v -> playNext(true));
        btnShuf.setOnClickListener(v -> {
            shuffleOn = !shuffleOn;
            setBg(act, btnShuf, shuffleOn ? 0xFFF97316 : 0xFF262626);
            savePrefs();
        });
        btnRep.setOnClickListener(v -> {
            repeatMode = (repeatMode + 1) % 3;
            if (mp != null && prepared) { try { mp.setLooping(repeatMode == 2); } catch (Throwable ignored) {} }
            btnRep.setText(repeatMode == 2 ? "Rep 1" : (repeatMode == 1 ? "Rep All" : "Rep"));
            setBg(act, btnRep, repeatMode > 0 ? 0xFFF97316 : 0xFF262626);
            savePrefs();
        });
        btnMute.setOnClickListener(v -> {
            muted = !muted;
            if (mp != null && prepared) { try { mp.setVolume(muted ? 0f : 1f, muted ? 0f : 1f); } catch (Throwable ignored) {} }
            btnMute.setText(muted ? "Muted" : "Sound");
            setBg(act, btnMute, muted ? 0xFFB91C1C : 0xFF262626);
        });
        final int[] sleepOpts = {0, 10, 20, 30, 60};
        btnSleep.setOnClickListener(v -> {
            MAIN.removeCallbacks(sleepStopper);
            int idx = 0;
            for (int i = 0; i < sleepOpts.length; i++) if (sleepOpts[i] == sleepMinsActive) { idx = i; break; }
            sleepMinsActive = sleepOpts[(idx + 1) % sleepOpts.length];
            if (sleepMinsActive == 0) {
                btnSleep.setText("Timer"); setBg(act, btnSleep, 0xFF262626);
                Toast.makeText(act, "Sleep Timer band kar diya", Toast.LENGTH_SHORT).show();
            } else {
                btnSleep.setText(sleepMinsActive + "m"); setBg(act, btnSleep, 0xFFF97316);
                MAIN.postDelayed(sleepStopper, sleepMinsActive * 60000L);
                Toast.makeText(act, sleepMinsActive + " min baad audio pause ho jayega", Toast.LENGTH_SHORT).show();
            }
        });

        final boolean[] dragging = {false};
        final boolean[] dlgClosed = {false};
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) { dragging[0] = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging[0] = false; }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (u && mp != null && prepared) { tvCur.setText(fmt(pr)); try { mp.seekTo(pr); } catch (Throwable ignored) {} }
            }
        });

        final Runnable refreshUi = () -> {
            if (dlgClosed[0]) return;
            tvTitle.setText(curTitle.isEmpty() ? file.getName() : curTitle);
            tvTrackNum.setText(queue.size() > 1 ? ("Up Next " + (curIdx + 1) + "/" + queue.size()) : "Pro Audio");
            boolean playing = (mp != null && prepared && mp.isPlaying());
            btnPlay.setText(playing ? "Pause" : "Play");
            tvMeta.setText(String.format(Locale.US, "%s • %.2fx • Bass %d%%", playing ? "Playing" : (prepared ? "Paused" : "Loading..."), speedVal, bassPct));
            btnSleep.setText(sleepMinsActive > 0 ? (sleepMinsActive + "m") : "Timer");
            setBg(act, btnSleep, sleepMinsActive > 0 ? 0xFFF97316 : 0xFF262626);
            qAdapter.notifyDataSetChanged();
            if (curTab[0] == 1) buildEqUi.run();
        };
        uiRefreshCb = refreshUi;
        refreshUi.run();

        final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (dlgClosed[0]) return;
                if (mp != null && prepared && !dragging[0]) {
                    try {
                        int pos = mp.getCurrentPosition(), dur = mp.getDuration();
                        if (dur > 0) { seek.setMax(dur); seek.setProgress(pos); tvCur.setText(fmt(pos)); tvDur.setText(fmt(dur)); }
                        btnPlay.setText(mp.isPlaying() ? "Pause" : "Play");
                    } catch (Throwable ignored) {}
                }
                MAIN.postDelayed(this, 300);
            }
        };
        MAIN.post(ticker);

        dlg.setOnDismissListener(d -> {
            dlgClosed[0] = true;
            if (uiRefreshCb == refreshUi) uiRefreshCb = null;
            MAIN.removeCallbacks(ticker);
        });

        dlg.setContentView(root);
        if (dlg.getWindow() != null) {
            int sw = act.getResources().getDisplayMetrics().widthPixels;
            int sh = act.getResources().getDisplayMetrics().heightPixels;
            dlg.getWindow().setLayout((int) (sw * 0.95), (int) (sh * 0.86));
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dlg.show();
    }
}
