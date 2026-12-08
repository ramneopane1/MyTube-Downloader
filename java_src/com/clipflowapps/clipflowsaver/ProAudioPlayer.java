package com.clipflowapps.clipflowsaver;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.media.audiofx.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;

public class ProAudioPlayer {
    private static final String PREF = "mytube_audio_v94";
    private static final String CH_ID = "mytube_media_v95";
    private static final int NOTIF_ID = 4201;
    private static final int ORANGE = 0xFFF97316;
    private static final int BG_DARK = 0xFF161616;
    private static final int BG_CARD = 0xFF222222;
    private static final String ACT_PREV = "com.clipflowapps.clipflowsaver.AUD_PREV";
    private static final String ACT_TOGGLE = "com.clipflowapps.clipflowsaver.AUD_TOGGLE";
    private static final String ACT_NEXT = "com.clipflowapps.clipflowsaver.AUD_NEXT";
    private static final String ACT_STOP = "com.clipflowapps.clipflowsaver.AUD_STOP";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService META_POOL = Executors.newSingleThreadExecutor();
    private static final LruCache<String, TrackMeta> META_CACHE = new LruCache<>(64);

    private static Context appCtx;
    private static MediaPlayer mp;
    private static MediaSession mediaSession;
    private static Equalizer eq;
    private static BassBoost bass;
    private static Virtualizer virt;
    private static LoudnessEnhancer loud;
    private static AudioManager audioMgr;
    private static Object focusReqObj;

    private static final List<File> queue = new ArrayList<>();
    private static int curIdx = 0;
    private static String curTitle = "";
    private static String curArtist = "MyTube Music";
    private static Bitmap curArt;
    private static Bitmap curBlurArt;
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
    private static boolean shuffleOn = false;
    private static int repeatMode = 0; // 0=Off, 1=All, 2=One
    private static int sleepMinsActive = 0;
    private static final int[] savedBands = new int[10];
    private static boolean prefsLoaded = false;

    private static Runnable uiRefreshCb;

    private static class TrackMeta {
        String title;
        String artist;
        long durMs;
        Bitmap art;
        Bitmap blur;
    }

    private static final Runnable sleepStopper = () -> {
        sleepMinsActive = 0;
        if (mp != null && prepared) {
            try { if (mp.isPlaying()) mp.pause(); } catch (Throwable ignored) {}
        }
        syncSessionState();
        updateNotif();
        notifyUi();
    };

    private static final AudioManager.OnAudioFocusChangeListener focusListener = ch -> {
        if (!focusEnabled || mp == null || !prepared) return;
        try {
            if (ch == AudioManager.AUDIOFOCUS_LOSS) {
                pausedByFocus = false;
                if (mp.isPlaying()) mp.pause();
                syncSessionState(); updateNotif(); notifyUi();
            } else if (ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (mp.isPlaying()) { pausedByFocus = true; mp.pause(); syncSessionState(); updateNotif(); notifyUi(); }
            } else if (ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                mp.setVolume(0.25f, 0.25f);
            } else if (ch == AudioManager.AUDIOFOCUS_GAIN) {
                mp.setVolume(1f, 1f);
                if (pausedByFocus) { pausedByFocus = false; mp.start(); syncSessionState(); updateNotif(); notifyUi(); }
            }
        } catch (Throwable ignored) {}
    };

    private static final BroadcastReceiver notifReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i == null || i.getAction() == null) return;
            String a = i.getAction();
            if (ACT_TOGGLE.equals(a)) togglePlay();
            else if (ACT_NEXT.equals(a)) playNext();
            else if (ACT_PREV.equals(a)) playPrev();
            else if (ACT_STOP.equals(a)) stopEngine();
        }
    };

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static String fmt(long ms) {
        if (ms < 0) ms = 0;
        long sec = ms / 1000L;
        return String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L);
    }

    private static String cleanFileName(String raw) {
        if (raw == null) return "Audio";
        String s = raw.replaceFirst("\\.[^.]+$", "");
        s = s.replace('_', ' ').replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? raw : s;
    }

    private static Bitmap makeDefaultArt(String seed, boolean priv) {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        int h = Math.abs((seed != null ? seed : "m").hashCode());
        int c1 = priv ? 0xFF1E293B : Color.HSVToColor(new float[]{(h % 360), 0.65f, 0.55f});
        int c2 = priv ? 0xFF0F172A : Color.HSVToColor(new float[]{((h + 45) % 360), 0.72f, 0.22f});
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 256, 256, c1, c2, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, 256, 256, p);
        p.setShader(null);
        p.setColor(0x33FFFFFF);
        cv.drawCircle(128, 128, 68, p);
        p.setColor(Color.WHITE);
        p.setTextSize(priv ? 56 : 86);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        cv.drawText(priv ? "LOCK" : "♫", 128, priv ? 148 : 158, p);
        return b;
    }

    private static Bitmap makeBlurBackdrop(Bitmap src) {
        if (src == null) return null;
        try {
            Bitmap tiny = Bitmap.createScaledBitmap(src, 20, 14, true);
            Bitmap out = Bitmap.createScaledBitmap(tiny, 180, 110, true);
            Canvas cv = new Canvas(out);
            cv.drawColor(0x8A121212);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    private static Bitmap makeRoundedBmp(Bitmap src, int sizePx, int radPx) {
        if (src == null) return null;
        Bitmap sc = Bitmap.createScaledBitmap(src, sizePx, sizePx, true);
        Bitmap out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(sc, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, sizePx, sizePx), radPx, radPx, p);
        return out;
    }

    private static TrackMeta loadMetaSync(File f, boolean priv) {
        String key = (priv ? "P:" : "N:") + f.getAbsolutePath();
        TrackMeta cached = META_CACHE.get(key);
        if (cached != null) return cached;
        TrackMeta tm = new TrackMeta();
        tm.title = priv ? "Private Audio" : cleanFileName(f.getName());
        tm.artist = priv ? "MyTube Locker" : "MyTube Music";
        tm.durMs = 0L;
        if (!priv) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(f.getAbsolutePath());
                String t = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                String a = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
                String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (t != null && !t.trim().isEmpty()) tm.title = t.trim();
                if (a != null && !a.trim().isEmpty()) tm.artist = a.trim();
                if (d != null) { try { tm.durMs = Long.parseLong(d.trim()); } catch (Throwable ignored) {} }
                byte[] pic = mmr.getEmbeddedPicture();
                if (pic != null && pic.length > 0) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
                    int s = 1;
                    while (o.outWidth / s > 360 && o.outHeight / s > 360) s *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = s;
                    tm.art = BitmapFactory.decodeByteArray(pic, 0, pic.length, o2);
                }
            } catch (Throwable ignored) {
            } finally {
                try { mmr.release(); } catch (Throwable ignored) {}
            }
        }
        if (tm.art == null) tm.art = makeDefaultArt(f.getName(), priv);
        tm.blur = makeBlurBackdrop(tm.art);
        META_CACHE.put(key, tm);
        return tm;
    }

    private static Bitmap makeNotifIconBmp(String kind) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setStyle(Paint.Style.FILL);
        drawGlyph(cv, p, kind, 64, 64, Color.WHITE);
        return b;
    }

    private static void drawGlyph(Canvas cv, Paint p, String k, float w, float h, int color) {
        float cx = w / 2f, cy = h / 2f, u = Math.min(w, h) * 0.28f;
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path pt = new Path();
        if ("play".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            pt.moveTo(cx - u * 0.65f, cy - u);
            pt.lineTo(cx + u * 1.05f, cy);
            pt.lineTo(cx - u * 0.65f, cy + u);
            pt.close();
            cv.drawPath(pt, p);
        } else if ("pause".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            float bw = u * 0.48f, gap = u * 0.36f;
            cv.drawRoundRect(new RectF(cx - gap - bw, cy - u, cx - gap, cy + u), bw * 0.3f, bw * 0.3f, p);
            cv.drawRoundRect(new RectF(cx + gap, cy - u, cx + gap + bw, cy + u), bw * 0.3f, bw * 0.3f, p);
        } else if ("prev".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            cv.drawRect(cx - u, cy - u * 0.85f, cx - u * 0.68f, cy + u * 0.85f, p);
            pt.moveTo(cx - u * 0.55f, cy);
            pt.lineTo(cx + u * 0.95f, cy - u * 0.85f);
            pt.lineTo(cx + u * 0.95f, cy + u * 0.85f);
            pt.close();
            cv.drawPath(pt, p);
        } else if ("next".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            cv.drawRect(cx + u * 0.68f, cy - u * 0.85f, cx + u, cy + u * 0.85f, p);
            pt.moveTo(cx + u * 0.55f, cy);
            pt.lineTo(cx - u * 0.95f, cy - u * 0.85f);
            pt.lineTo(cx - u * 0.95f, cy + u * 0.85f);
            pt.close();
            cv.drawPath(pt, p);
        } else if ("rew".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            pt.moveTo(cx - u * 1.05f, cy); pt.lineTo(cx, cy - u * 0.78f); pt.lineTo(cx, cy + u * 0.78f); pt.close();
            pt.moveTo(cx - u * 0.05f, cy); pt.lineTo(cx + u, cy - u * 0.78f); pt.lineTo(cx + u, cy + u * 0.78f); pt.close();
            cv.drawPath(pt, p);
        } else if ("fwd".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            pt.moveTo(cx + u * 1.05f, cy); pt.lineTo(cx, cy - u * 0.78f); pt.lineTo(cx, cy + u * 0.78f); pt.close();
            pt.moveTo(cx + u * 0.05f, cy); pt.lineTo(cx - u, cy - u * 0.78f); pt.lineTo(cx - u, cy + u * 0.78f); pt.close();
            cv.drawPath(pt, p);
        } else if ("close".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.28f);
            cv.drawLine(cx - u * 0.7f, cy - u * 0.7f, cx + u * 0.7f, cy + u * 0.7f, p);
            cv.drawLine(cx + u * 0.7f, cy - u * 0.7f, cx - u * 0.7f, cy + u * 0.7f, p);
        } else if ("down".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.28f);
            pt.moveTo(cx - u * 0.8f, cy - u * 0.35f); pt.lineTo(cx, cy + u * 0.45f); pt.lineTo(cx + u * 0.8f, cy - u * 0.35f);
            cv.drawPath(pt, p);
        } else if ("more".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            float r = u * 0.22f;
            cv.drawCircle(cx, cy - u * 0.75f, r, p);
            cv.drawCircle(cx, cy, r, p);
            cv.drawCircle(cx, cy + u * 0.75f, r, p);
        } else if ("timer".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawCircle(cx, cy + u * 0.1f, u * 0.82f, p);
            cv.drawLine(cx - u * 0.35f, cy - u * 0.95f, cx + u * 0.35f, cy - u * 0.95f, p);
            p.setStyle(Paint.Style.FILL); p.setTextSize(u * 0.95f); p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(true);
            cv.drawText("Z", cx, cy + u * 0.45f, p);
        } else if ("share".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawLine(cx - u * 0.55f, cy, cx + u * 0.5f, cy - u * 0.65f, p);
            cv.drawLine(cx - u * 0.55f, cy, cx + u * 0.5f, cy + u * 0.65f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(cx - u * 0.55f, cy, u * 0.28f, p);
            cv.drawCircle(cx + u * 0.55f, cy - u * 0.65f, u * 0.28f, p);
            cv.drawCircle(cx + u * 0.55f, cy + u * 0.65f, u * 0.28f, p);
        } else if ("repeat".equals(k) || "repeat1".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawLine(cx - u * 0.8f, cy - u * 0.45f, cx + u * 0.75f, cy - u * 0.45f, p);
            cv.drawLine(cx + u * 0.4f, cy - u * 0.8f, cx + u * 0.78f, cy - u * 0.45f, p);
            cv.drawLine(cx + u * 0.4f, cy - u * 0.1f, cx + u * 0.78f, cy - u * 0.45f, p);
            cv.drawLine(cx + u * 0.8f, cy + u * 0.45f, cx - u * 0.75f, cy + u * 0.45f, p);
            cv.drawLine(cx - u * 0.4f, cy + u * 0.1f, cx - u * 0.78f, cy + u * 0.45f, p);
            cv.drawLine(cx - u * 0.4f, cy + u * 0.8f, cx - u * 0.78f, cy + u * 0.45f, p);
            if ("repeat1".equals(k)) {
                p.setStyle(Paint.Style.FILL); p.setTextSize(u * 0.78f); p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(true);
                cv.drawText("1", cx, cy + u * 0.28f, p);
            }
        } else if ("shuffle".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawLine(cx - u * 0.8f, cy - u * 0.55f, cx + u * 0.75f, cy + u * 0.55f, p);
            cv.drawLine(cx - u * 0.8f, cy + u * 0.55f, cx + u * 0.75f, cy - u * 0.55f, p);
            cv.drawLine(cx + u * 0.35f, cy - u * 0.65f, cx + u * 0.78f, cy - u * 0.55f, p);
            cv.drawLine(cx + u * 0.35f, cy + u * 0.65f, cx + u * 0.78f, cy + u * 0.55f, p);
        }
    }

    private static class GlyphBtn extends View {
        String glyph;
        int color = Color.WHITE;
        boolean circleBg = false;
        int bgColor = Color.WHITE;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GlyphBtn(Context c, String g, int col) { super(c); glyph = g; color = col; }
        void setState(String g, int col) { glyph = g; color = col; invalidate(); }

        @Override protected void onDraw(Canvas cv) {
            if (circleBg) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(bgColor);
                float r = Math.min(getWidth(), getHeight()) * 0.46f;
                cv.drawCircle(getWidth() / 2f, getHeight() / 2f, r, paint);
            }
            drawGlyph(cv, paint, glyph, getWidth(), getHeight(), color);
        }
    }

    private static class WaveformView extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float[] phases = new float[26];
        boolean animating = false;
        long tick = 0;

        WaveformView(Context c) {
            super(c);
            p.setColor(0xEEFFFFFF);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < phases.length; i++) phases[i] = i * 0.62f;
        }

        void step(boolean playing) {
            animating = playing;
            if (playing) tick++;
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cy = h / 2f;
            int n = phases.length;
            float stepX = w / (float) (n + 1);
            p.setStrokeWidth(Math.max(3f, stepX * 0.34f));
            for (int i = 0; i < n; i++) {
                float x = stepX * (i + 1);
                float halfH;
                if (!animating) {
                    halfH = 1.6f;
                } else {
                    float centerWeight = 1f - Math.abs((i - (n - 1) / 2f) / (n / 2f));
                    float wave = (float) Math.abs(Math.sin(tick * 0.35f + phases[i]) * Math.cos(tick * 0.19f + i * 0.9f));
                    halfH = Math.max(2.5f, (h * 0.42f) * (0.14f + 0.86f * centerWeight * wave));
                }
                cv.drawLine(x, cy - halfH, x, cy + halfH, p);
            }
        }
    }

    private static void ensureInit(Context c) {
        if (appCtx == null && c != null) appCtx = c.getApplicationContext();
        if (audioMgr == null && appCtx != null) audioMgr = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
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
            f.addAction(ACT_PREV); f.addAction(ACT_TOGGLE); f.addAction(ACT_NEXT); f.addAction(ACT_STOP);
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    Method m = Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class, int.class);
                    m.invoke(appCtx, notifReceiver, f, 4);
                } else {
                    appCtx.registerReceiver(notifReceiver, f);
                }
            } catch (Throwable t) {
                try { appCtx.registerReceiver(notifReceiver, f); } catch (Throwable ignored) {}
            }
        }
        ensureMediaSession();
    }

    private static void ensureMediaSession() {
        if (mediaSession != null || appCtx == null || Build.VERSION.SDK_INT < 21) return;
        try {
            mediaSession = new MediaSession(appCtx, "MyTubeProAudioV95");
            mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            mediaSession.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { if (mp != null && prepared && !mp.isPlaying()) togglePlay(); }
                @Override public void onPause() { if (mp != null && prepared && mp.isPlaying()) togglePlay(); }
                @Override public void onSkipToNext() { playNext(); }
                @Override public void onSkipToPrevious() { playPrev(); }
                @Override public void onStop() { stopEngine(); }
                @Override public void onSeekTo(long pos) {
                    if (mp != null && prepared) {
                        try {
                            mp.seekTo((int) Math.max(0, Math.min(mp.getDuration(), pos)));
                            syncSessionState();
                            notifyUi();
                        } catch (Throwable ignored) {}
                    }
                }
            });
            mediaSession.setActive(true);
        } catch (Throwable ignored) {}
    }

    private static void syncSessionMetadata() {
        if (mediaSession == null || Build.VERSION.SDK_INT < 21) return;
        try {
            long dur = (mp != null && prepared) ? Math.max(0L, mp.getDuration()) : 0L;
            String nTitle = isPrivateMode ? "Private Audio" : (curTitle.isEmpty() ? "MyTube Audio" : curTitle);
            String nArt = isPrivateMode ? "MyTube Locker" : curArtist;
            Bitmap bmp = (curArt != null) ? curArt : makeDefaultArt(nTitle, isPrivateMode);
            MediaMetadata.Builder mb = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, nTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, nArt)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, dur)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
                .putBitmap(MediaMetadata.METADATA_KEY_ART, bmp);
            mediaSession.setMetadata(mb.build());
        } catch (Throwable ignored) {}
    }

    private static void syncSessionState() {
        if (mediaSession == null || Build.VERSION.SDK_INT < 21) return;
        try {
            boolean playing = (mp != null && prepared && mp.isPlaying());
            long pos = (mp != null && prepared) ? Math.max(0L, mp.getCurrentPosition()) : 0L;
            long acts = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP;
            PlaybackState ps = new PlaybackState.Builder()
                .setActions(acts)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, pos, playing ? speedVal : 0f)
                .build();
            mediaSession.setPlaybackState(ps);
            mediaSession.setActive(true);
        } catch (Throwable ignored) {}
    }

    private static void savePrefs() {
        if (appCtx == null) return;
        SharedPreferences.Editor ed = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        ed.putFloat("spd", speedVal).putFloat("pit", pitchVal).putInt("bass", bassPct).putInt("virt", virtPct)
          .putBoolean("eq_on", eqEnabled).putBoolean("stable", stableVol).putBoolean("focus", focusEnabled)
          .putBoolean("shuf", shuffleOn).putInt("rep", repeatMode);
        for (int i = 0; i < savedBands.length; i++) ed.putInt("b" + i, savedBands[i]);
        ed.apply();
    }

    private static boolean isAudioFile(String n) {
        if (n == null) return false;
        String l = n.toLowerCase(Locale.US);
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
                if (f.isFile() && f.length() > 1000 && isAudioFile(f.getName())) map.put(f.getAbsolutePath(), f);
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
                AudioAttributes aa = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
                AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(aa).setOnAudioFocusChangeListener(focusListener).build();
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
            if (Build.VERSION.SDK_INT >= 26 && focusReqObj instanceof AudioFocusRequest) audioMgr.abandonAudioFocusRequest((AudioFocusRequest) focusReqObj);
            else audioMgr.abandonAudioFocus(focusListener);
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
                eq.setBandLevel(b, (short) Math.max(rng[0], Math.min(rng[1], savedBands[b])));
            }
        } catch (Throwable ignored) { eq = null; }
        try { bass = new BassBoost(0, sid); bass.setStrength((short) (bassPct * 10)); bass.setEnabled(bassPct > 0); } catch (Throwable ignored) { bass = null; }
        try { virt = new Virtualizer(0, sid); virt.setStrength((short) (virtPct * 10)); virt.setEnabled(virtPct > 0); } catch (Throwable ignored) { virt = null; }
        if (Build.VERSION.SDK_INT >= 19) {
            try { loud = new LoudnessEnhancer(sid); loud.setTargetGain(450); loud.setEnabled(stableVol); } catch (Throwable ignored) { loud = null; }
        }
    }

    private static void applySpeedPitch() {
        if (mp == null || !prepared || Build.VERSION.SDK_INT < 23) return;
        try {
            boolean wp = mp.isPlaying();
            PlaybackParams pp = mp.getPlaybackParams();
            pp.setSpeed(speedVal); pp.setPitch(pitchVal);
            mp.setPlaybackParams(pp);
            if (!wp) mp.pause();
            syncSessionState();
        } catch (Throwable ignored) {}
    }

    private static void playAt(int idx, String overrideTitle) {
        if (queue.isEmpty()) return;
        if (idx < 0) idx = queue.size() - 1;
        if (idx >= queue.size()) idx = 0;
        curIdx = idx;
        final File f = queue.get(curIdx);
        ensureMediaSession();

        TrackMeta tm = loadMetaSync(f, isPrivateMode);
        curTitle = (overrideTitle != null && !overrideTitle.isEmpty() && isPrivateMode)
            ? cleanFileName(overrideTitle)
            : tm.title;
        curArtist = tm.artist;
        curArt = tm.art;
        curBlurArt = tm.blur;

        prepared = false;
        pausedByFocus = false;
        releaseEffects();
        if (mp != null) {
            try { if (mp.isPlaying()) mp.stop(); } catch (Throwable ignored) {}
            try { mp.release(); } catch (Throwable ignored) {}
            mp = null;
        }
        mp = new MediaPlayer();
        try { if (appCtx != null) mp.setWakeMode(appCtx, PowerManager.PARTIAL_WAKE_LOCK); } catch (Throwable ignored) {}
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            } else {
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }
            mp.setDataSource(f.getAbsolutePath());
            mp.setOnPreparedListener(p -> {
                prepared = true;
                requestFocus();
                try { p.setLooping(repeatMode == 2); } catch (Throwable ignored) {}
                attachEffects(p.getAudioSessionId());
                p.start();
                applySpeedPitch();
                syncSessionMetadata();
                syncSessionState();
                updateNotif();
                notifyUi();
            });
            mp.setOnCompletionListener(p -> {
                if (repeatMode == 2) return;
                if (queue.size() > 1 && (shuffleOn || repeatMode == 1 || curIdx < queue.size() - 1)) {
                    playNext();
                } else {
                    syncSessionState(); updateNotif(); notifyUi();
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
            if (mp.isPlaying()) { mp.pause(); pausedByFocus = false; }
            else { requestFocus(); mp.start(); applySpeedPitch(); }
            syncSessionState(); updateNotif(); notifyUi();
        } catch (Throwable ignored) {}
    }

    private static void seekDelta(int deltaMs) {
        if (mp == null || !prepared) return;
        try {
            int np = Math.max(0, Math.min(mp.getDuration(), mp.getCurrentPosition() + deltaMs));
            mp.seekTo(np);
            syncSessionState(); notifyUi();
        } catch (Throwable ignored) {}
    }

    private static void playNext() {
        if (queue.isEmpty()) return;
        if (queue.size() == 1) {
            if (mp != null && prepared) { mp.seekTo(0); mp.start(); syncSessionState(); updateNotif(); notifyUi(); }
            return;
        }
        int next = shuffleOn ? new Random().nextInt(queue.size()) : ((curIdx + 1) % queue.size());
        if (shuffleOn && next == curIdx) next = (curIdx + 1) % queue.size();
        playAt(next, null);
    }

    private static void playPrev() {
        if (queue.isEmpty()) return;
        try {
            if (mp != null && prepared && mp.getCurrentPosition() > 3500) {
                mp.seekTo(0); syncSessionState(); notifyUi(); return;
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
        if (mediaSession != null && Build.VERSION.SDK_INT >= 21) {
            try { mediaSession.setActive(false); mediaSession.release(); } catch (Throwable ignored) {}
            mediaSession = null;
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

    private static void addMediaBtn(Notification.Builder nb, String glyph, int fallbackRes, String title, String act, int rc) {
        PendingIntent pi = actionPi(act, rc);
        if (Build.VERSION.SDK_INT >= 23) {
            nb.addAction(new Notification.Action.Builder(Icon.createWithBitmap(makeNotifIconBmp(glyph)), title, pi).build());
        } else {
            nb.addAction(fallbackRes, title, pi);
        }
    }

    private static void updateNotif() {
        if (appCtx == null || mp == null) return;
        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CH_ID, "Media Player", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(ch);
            }
            boolean playing = prepared && mp.isPlaying();
            String nTitle = isPrivateMode ? "Private Audio" : (curTitle.isEmpty() ? "MyTube Audio" : curTitle);
            String nSub = isPrivateMode ? "MyTube Locker" : curArtist;
            Bitmap art = (curArt != null) ? curArt : makeDefaultArt(nTitle, isPrivateMode);

            Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(appCtx, CH_ID)
                : new Notification.Builder(appCtx);
            int smallIc = android.R.drawable.ic_media_play;
            try { int ai = appCtx.getApplicationInfo().icon; if (ai != 0) smallIc = ai; } catch (Throwable ignored) {}

            nb.setContentTitle(nTitle)
              .setContentText(nSub)
              .setSmallIcon(smallIc)
              .setLargeIcon(art)
              .setOngoing(playing)
              .setOnlyAlertOnce(true)
              .setShowWhen(false)
              .setDeleteIntent(actionPi(ACT_STOP, 404));
            if (Build.VERSION.SDK_INT >= 21) {
                nb.setVisibility(Notification.VISIBILITY_PUBLIC)
                  .setCategory(Notification.CATEGORY_TRANSPORT);
            }

            Intent li = appCtx.getPackageManager().getLaunchIntentForPackage(appCtx.getPackageName());
            if (li != null) {
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
                nb.setContentIntent(PendingIntent.getActivity(appCtx, 400, li, fl));
            }

            addMediaBtn(nb, "prev", android.R.drawable.ic_media_previous, "Previous", ACT_PREV, 401);
            addMediaBtn(nb, playing ? "pause" : "play", playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? "Pause" : "Play", ACT_TOGGLE, 402);
            addMediaBtn(nb, "next", android.R.drawable.ic_media_next, "Next", ACT_NEXT, 403);
            addMediaBtn(nb, "close", android.R.drawable.ic_menu_close_clear_cancel, "Close", ACT_STOP, 404);

            if (Build.VERSION.SDK_INT >= 21 && mediaSession != null) {
                nb.setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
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

    private static void showEqDialog(final Activity act) {
        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(act, 16), dp(act, 16), dp(act, 16), dp(act, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1A1A); bg.setCornerRadius(dp(act, 16));
        box.setBackground(bg);

        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL); hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = new TextView(act); tv.setText("Equalizer & Bass"); tv.setTextColor(Color.WHITE); tv.setTextSize(16); tv.setTypeface(null, Typeface.BOLD);
        final TextView btnOn = new TextView(act);
        btnOn.setText(eqEnabled ? "ON" : "OFF"); btnOn.setTextColor(Color.WHITE); btnOn.setTextSize(12);
        btnOn.setPadding(dp(act, 12), dp(act, 5), dp(act, 12), dp(act, 5));
        GradientDrawable obg = new GradientDrawable(); obg.setColor(eqEnabled ? ORANGE : 0xFF333333); obg.setCornerRadius(dp(act, 14));
        btnOn.setBackground(obg);
        btnOn.setOnClickListener(v -> {
            eqEnabled = !eqEnabled;
            if (eq != null) { try { eq.setEnabled(eqEnabled); } catch (Throwable ignored) {} }
            btnOn.setText(eqEnabled ? "ON" : "OFF");
            obg.setColor(eqEnabled ? ORANGE : 0xFF333333);
            savePrefs();
        });
        hdr.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hdr.addView(btnOn);
        box.addView(hdr);

        ScrollView sv = new ScrollView(act);
        LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(act, 10), 0, dp(act, 6));

        if (eq != null) {
            try {
                short np = eq.getNumberOfPresets();
                if (np > 0) {
                    HorizontalScrollView hsv = new HorizontalScrollView(act);
                    hsv.setHorizontalScrollBarEnabled(false);
                    LinearLayout prow = new LinearLayout(act);
                    prow.setOrientation(LinearLayout.HORIZONTAL);
                    for (short pi = 0; pi < np; pi++) {
                        final short fpi = pi;
                        TextView pb = new TextView(act);
                        pb.setText(eq.getPresetName(fpi)); pb.setTextColor(Color.WHITE); pb.setTextSize(11);
                        pb.setPadding(dp(act, 11), dp(act, 6), dp(act, 11), dp(act, 6));
                        GradientDrawable pbg = new GradientDrawable(); pbg.setColor(0xFF2B2B2B); pbg.setCornerRadius(dp(act, 14));
                        pb.setBackground(pbg);
                        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        if (pi > 0) plp.leftMargin = dp(act, 6);
                        pb.setOnClickListener(v -> {
                            try {
                                eq.usePreset(fpi);
                                for (short b = 0; b < eq.getNumberOfBands() && b < savedBands.length; b++) savedBands[b] = eq.getBandLevel(b);
                                savePrefs();
                                Toast.makeText(act, "Preset: " + eq.getPresetName(fpi), Toast.LENGTH_SHORT).show();
                                d.dismiss(); showEqDialog(act);
                            } catch (Throwable ignored) {}
                        });
                        prow.addView(pb, plp);
                    }
                    hsv.addView(prow);
                    content.addView(hsv);
                }
                short nb = eq.getNumberOfBands();
                final short[] rng = eq.getBandLevelRange();
                final int span = Math.max(1, rng[1] - rng[0]);
                for (short b = 0; b < nb && b < savedBands.length; b++) {
                    final short fb = b;
                    int hz = eq.getCenterFreq(fb) / 1000;
                    String fl = hz >= 1000 ? String.format(Locale.US, "%.1fk", hz / 1000f) : (hz + "Hz");
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, dp(act, 5), 0, dp(act, 5));
                    TextView l1 = new TextView(act); l1.setText(fl); l1.setTextColor(0xFFD4D4D4); l1.setTextSize(12); l1.setWidth(dp(act, 48));
                    SeekBar sb = new SeekBar(act); sb.setMax(span); sb.setProgress(Math.max(0, Math.min(span, eq.getBandLevel(fb) - rng[0])));
                    tintSeekBar(sb);
                    final TextView l2 = new TextView(act); l2.setText((eq.getBandLevel(fb) / 100) + "dB"); l2.setTextColor(ORANGE); l2.setTextSize(11); l2.setWidth(dp(act, 38));
                    sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                        @Override public void onStartTrackingTouch(SeekBar s) {}
                        @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
                        @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                            if (!u || eq == null) return;
                            short lv = (short) (rng[0] + pr); savedBands[fb] = lv; l2.setText((lv / 100) + "dB");
                            try { eq.setBandLevel(fb, lv); } catch (Throwable ignored) {}
                        }
                    });
                    row.addView(l1); row.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); row.addView(l2);
                    content.addView(row);
                }
            } catch (Throwable ignored) {}
        }

        // Bass Boost
        LinearLayout br = new LinearLayout(act); br.setOrientation(LinearLayout.HORIZONTAL); br.setGravity(Gravity.CENTER_VERTICAL); br.setPadding(0, dp(act, 8), 0, dp(act, 4));
        TextView bl = new TextView(act); bl.setText("Bass"); bl.setTextColor(Color.WHITE); bl.setTextSize(12); bl.setWidth(dp(act, 48));
        SeekBar bsb = new SeekBar(act); bsb.setMax(100); bsb.setProgress(bassPct); tintSeekBar(bsb);
        final TextView bv = new TextView(act); bv.setText(bassPct + "%"); bv.setTextColor(ORANGE); bv.setTextSize(11); bv.setWidth(dp(act, 38));
        bsb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                bassPct = pr; bv.setText(pr + "%");
                if (bass != null) { try { bass.setEnabled(pr > 0); bass.setStrength((short) (pr * 10)); } catch (Throwable ignored) {} }
            }
        });
        br.addView(bl); br.addView(bsb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); br.addView(bv);
        content.addView(br);

        // Virtualizer
        LinearLayout vr = new LinearLayout(act); vr.setOrientation(LinearLayout.HORIZONTAL); vr.setGravity(Gravity.CENTER_VERTICAL); vr.setPadding(0, dp(act, 4), 0, dp(act, 6));
        TextView vl = new TextView(act); vl.setText("3D Virt"); vl.setTextColor(Color.WHITE); vl.setTextSize(12); vl.setWidth(dp(act, 48));
        SeekBar vsb = new SeekBar(act); vsb.setMax(100); vsb.setProgress(virtPct); tintSeekBar(vsb);
        final TextView vv = new TextView(act); vv.setText(virtPct + "%"); vv.setTextColor(ORANGE); vv.setTextSize(11); vv.setWidth(dp(act, 38));
        vsb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                virtPct = pr; vv.setText(pr + "%");
                if (virt != null) { try { virt.setEnabled(pr > 0); virt.setStrength((short) (pr * 10)); } catch (Throwable ignored) {} }
            }
        });
        vr.addView(vl); vr.addView(vsb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); vr.addView(vv);
        content.addView(vr);

        sv.addView(content);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bot = new LinearLayout(act); bot.setOrientation(LinearLayout.HORIZONTAL); bot.setPadding(0, dp(act, 8), 0, 0);
        Button bRes = new Button(act); bRes.setText("Reset"); bRes.setTextColor(Color.WHITE); bRes.setBackgroundColor(0xFF333333);
        Button bOk = new Button(act); bOk.setText("Done"); bOk.setTextColor(Color.WHITE); bOk.setBackgroundColor(ORANGE);
        bRes.setOnClickListener(v -> {
            Arrays.fill(savedBands, 0); bassPct = 0; virtPct = 0;
            if (eq != null) { try { for (short b = 0; b < eq.getNumberOfBands(); b++) eq.setBandLevel(b, (short) 0); } catch (Throwable ignored) {} }
            if (bass != null) { try { bass.setStrength((short) 0); bass.setEnabled(false); } catch (Throwable ignored) {} }
            if (virt != null) { try { virt.setStrength((short) 0); virt.setEnabled(false); } catch (Throwable ignored) {} }
            savePrefs(); d.dismiss(); showEqDialog(act);
        });
        bOk.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); l1.rightMargin = dp(act, 8);
        bot.addView(bRes, l1); bot.addView(bOk, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(bot);

        d.setContentView(box);
        if (d.getWindow() != null) {
            int sw = act.getResources().getDisplayMetrics().widthPixels;
            int sh = act.getResources().getDisplayMetrics().heightPixels;
            d.getWindow().setLayout((int) (sw * 0.92), (int) (sh * 0.65));
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        d.show();
    }

    private static void showSpeedPitchDialog(final Activity act) {
        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(act, 18), dp(act, 18), dp(act, 18), dp(act, 16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1A1A); bg.setCornerRadius(dp(act, 16));
        box.setBackground(bg);

        TextView hdr = new TextView(act); hdr.setText("Speed & Pitch"); hdr.setTextColor(Color.WHITE); hdr.setTextSize(16); hdr.setTypeface(null, Typeface.BOLD);
        box.addView(hdr);

        final TextView tSp = new TextView(act); tSp.setText(String.format(Locale.US, "Speed: %.2fx", speedVal)); tSp.setTextColor(0xFFD4D4D4); tSp.setPadding(0, dp(act, 14), 0, dp(act, 4));
        final SeekBar sSp = new SeekBar(act); sSp.setMax(30); sSp.setProgress(Math.round((speedVal - 0.5f) / 0.05f)); tintSeekBar(sSp);
        sSp.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                speedVal = 0.5f + pr * 0.05f; tSp.setText(String.format(Locale.US, "Speed: %.2fx", speedVal)); applySpeedPitch();
            }
        });
        box.addView(tSp); box.addView(sSp);

        final TextView tPi = new TextView(act); tPi.setText(String.format(Locale.US, "Pitch: %.2fx", pitchVal)); tPi.setTextColor(0xFFD4D4D4); tPi.setPadding(0, dp(act, 12), 0, dp(act, 4));
        final SeekBar sPi = new SeekBar(act); sPi.setMax(30); sPi.setProgress(Math.round((pitchVal - 0.5f) / 0.05f)); tintSeekBar(sPi);
        sPi.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                pitchVal = 0.5f + pr * 0.05f; tPi.setText(String.format(Locale.US, "Pitch: %.2fx", pitchVal)); applySpeedPitch();
            }
        });
        box.addView(tPi); box.addView(sPi);

        LinearLayout bot = new LinearLayout(act); bot.setOrientation(LinearLayout.HORIZONTAL); bot.setPadding(0, dp(act, 16), 0, 0);
        Button bRes = new Button(act); bRes.setText("Reset 1.0x"); bRes.setTextColor(Color.WHITE); bRes.setBackgroundColor(0xFF333333);
        Button bOk = new Button(act); bOk.setText("Done"); bOk.setTextColor(Color.WHITE); bOk.setBackgroundColor(ORANGE);
        bRes.setOnClickListener(v -> { speedVal = 1.0f; pitchVal = 1.0f; sSp.setProgress(10); sPi.setProgress(10); tSp.setText("Speed: 1.00x"); tPi.setText("Pitch: 1.00x"); applySpeedPitch(); savePrefs(); });
        bOk.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); l1.rightMargin = dp(act, 8);
        bot.addView(bRes, l1); bot.addView(bOk, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(bot);

        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setLayout((int) (act.getResources().getDisplayMetrics().widthPixels * 0.90), ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        d.show();
    }

    private static void tintSeekBar(SeekBar sb) {
        try {
            if (sb.getProgressDrawable() != null) sb.getProgressDrawable().setColorFilter(ORANGE, PorterDuff.Mode.SRC_IN);
            if (sb.getThumb() != null) sb.getThumb().setColorFilter(ORANGE, PorterDuff.Mode.SRC_IN);
        } catch (Throwable ignored) {}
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

        final Dialog dlg = new Dialog(act, android.R.style.Theme_Black_NoTitleBar);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null && Build.VERSION.SDK_INT >= 21) {
            try {
                dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                dlg.getWindow().setStatusBarColor(BG_DARK);
                dlg.getWindow().setNavigationBarColor(BG_DARK);
            } catch (Throwable ignored) {}
        }

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG_DARK);

        // === 1. YMUSIC TOP BAR ===
        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(act, 8), dp(act, 8), dp(act, 8), dp(act, 8));

        GlyphBtn btnDown = new GlyphBtn(act, "down", Color.WHITE);
        top.addView(btnDown, new LinearLayout.LayoutParams(dp(act, 40), dp(act, 40)));
        top.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));

        if (onShare != null) {
            GlyphBtn btnShare = new GlyphBtn(act, "share", 0xFFE5E5E5);
            btnShare.setOnClickListener(v -> { try { onShare.run(); } catch (Throwable ignored) {} });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(act, 38), dp(act, 38));
            slp.rightMargin = dp(act, 6);
            top.addView(btnShare, slp);
        }

        final GlyphBtn btnTimer = new GlyphBtn(act, "timer", sleepMinsActive > 0 ? ORANGE : 0xFFE5E5E5);
        LinearLayout.LayoutParams tml = new LinearLayout.LayoutParams(dp(act, 38), dp(act, 38));
        tml.rightMargin = dp(act, 8);
        top.addView(btnTimer, tml);

        TextView badge = new TextView(act);
        badge.setText("Audio-only");
        badge.setTextColor(0xFFD4D4D4);
        badge.setTextSize(12);
        badge.setPadding(dp(act, 10), dp(act, 4), dp(act, 10), dp(act, 4));
        GradientDrawable bdg = new GradientDrawable();
        bdg.setColor(0xFF202020); bdg.setCornerRadius(dp(act, 6)); bdg.setStroke(dp(act, 1), 0xFF525252);
        badge.setBackground(bdg);
        top.addView(badge);

        GlyphBtn btnMore = new GlyphBtn(act, "more", Color.WHITE);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(act, 38), dp(act, 38));
        mlp.leftMargin = dp(act, 4);
        top.addView(btnMore, mlp);
        root.addView(top);

        // === 2. HERO BLURRED COVER ART + LIVE WAVEFORM ===
        FrameLayout hero = new FrameLayout(act);
        hero.setBackgroundColor(0xFF1F1A17);
        final ImageView ivBlur = new ImageView(act);
        ivBlur.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(ivBlur, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout heroIn = new LinearLayout(act);
        heroIn.setOrientation(LinearLayout.HORIZONTAL);
        heroIn.setGravity(Gravity.CENTER_VERTICAL);
        heroIn.setPadding(dp(act, 18), dp(act, 16), dp(act, 18), dp(act, 16));

        final ImageView ivArt = new ImageView(act);
        ivArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroIn.addView(ivArt, new LinearLayout.LayoutParams(dp(act, 118), dp(act, 118)));

        final WaveformView wave = new WaveformView(act);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, dp(act, 88), 1f);
        wlp.leftMargin = dp(act, 16);
        heroIn.addView(wave, wlp);

        hero.addView(heroIn, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(hero, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 190)));

        // === 3. TITLE + ARTIST ===
        final TextView tvTitle = new TextView(act);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvTitle.setPadding(dp(act, 18), dp(act, 14), dp(act, 18), dp(act, 2));
        root.addView(tvTitle);

        final TextView tvArtist = new TextView(act);
        tvArtist.setTextColor(0xFF9CA3AF);
        tvArtist.setTextSize(13);
        tvArtist.setGravity(Gravity.CENTER);
        tvArtist.setMaxLines(1);
        tvArtist.setEllipsize(TextUtils.TruncateAt.END);
        tvArtist.setPadding(dp(act, 18), 0, dp(act, 18), dp(act, 10));
        root.addView(tvArtist);

        // === 4. ORANGE SEEKBAR + TIMESTAMPS ===
        final SeekBar seek = new SeekBar(act);
        tintSeekBar(seek);
        LinearLayout.LayoutParams sklp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sklp.leftMargin = dp(act, 8); sklp.rightMargin = dp(act, 8);
        root.addView(seek, sklp);

        LinearLayout tmRow = new LinearLayout(act);
        tmRow.setOrientation(LinearLayout.HORIZONTAL);
        tmRow.setPadding(dp(act, 18), 0, dp(act, 18), dp(act, 6));
        final TextView tvCur = new TextView(act); tvCur.setText("00:00"); tvCur.setTextColor(0xFFA3A3A3); tvCur.setTextSize(12);
        final TextView tvDur = new TextView(act); tvDur.setText("00:00"); tvDur.setTextColor(0xFFA3A3A3); tvDur.setTextSize(12);
        tmRow.addView(tvCur);
        tmRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        tmRow.addView(tvDur);
        root.addView(tmRow);

        // === 5. FIVE VECTOR CONTROLS (<< |< [PLAY] >| >>) ===
        LinearLayout ctrl = new LinearLayout(act);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER);
        ctrl.setPadding(dp(act, 10), dp(act, 4), dp(act, 10), dp(act, 12));

        GlyphBtn bRew = new GlyphBtn(act, "rew", Color.WHITE);
        GlyphBtn bPrev = new GlyphBtn(act, "prev", Color.WHITE);
        final GlyphBtn bPlay = new GlyphBtn(act, "pause", 0xFF161616);
        bPlay.circleBg = true; bPlay.bgColor = Color.WHITE;
        GlyphBtn bNext = new GlyphBtn(act, "next", Color.WHITE);
        GlyphBtn bFwd = new GlyphBtn(act, "fwd", Color.WHITE);

        int sSm = dp(act, 44), sBig = dp(act, 64), gap = dp(act, 12);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(sSm, sSm);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(sSm, sSm); lp2.leftMargin = gap;
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(sBig, sBig); lp3.leftMargin = gap + 4; lp3.rightMargin = gap + 4;
        LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(sSm, sSm); lp4.rightMargin = gap;
        LinearLayout.LayoutParams lp5 = new LinearLayout.LayoutParams(sSm, sSm);
        ctrl.addView(bRew, lp1); ctrl.addView(bPrev, lp2); ctrl.addView(bPlay, lp3); ctrl.addView(bNext, lp4); ctrl.addView(bFwd, lp5);
        root.addView(ctrl);

        // === 6. UP NEXT HEADER ===
        LinearLayout qHdr = new LinearLayout(act);
        qHdr.setOrientation(LinearLayout.HORIZONTAL);
        qHdr.setGravity(Gravity.CENTER_VERTICAL);
        qHdr.setPadding(dp(act, 16), dp(act, 6), dp(act, 12), dp(act, 6));
        final TextView tvUpNext = new TextView(act);
        tvUpNext.setTextColor(Color.WHITE); tvUpNext.setTextSize(14); tvUpNext.setTypeface(null, Typeface.BOLD);
        final GlyphBtn bRep = new GlyphBtn(act, repeatMode == 2 ? "repeat1" : "repeat", repeatMode > 0 ? ORANGE : 0xFFB5B5B5);
        final GlyphBtn bShuf = new GlyphBtn(act, "shuffle", shuffleOn ? ORANGE : 0xFFB5B5B5);
        qHdr.addView(tvUpNext, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        qHdr.addView(bRep, new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36)));
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36)); shLp.leftMargin = dp(act, 8);
        qHdr.addView(bShuf, shLp);
        root.addView(qHdr);

        // === 7. UP NEXT QUEUE LIST ===
        final ListView lvQ = new ListView(act);
        lvQ.setDividerHeight(0);
        lvQ.setDivider(null);
        final BaseAdapter qAdapter = new BaseAdapter() {
            @Override public int getCount() { return queue.size(); }
            @Override public Object getItem(int i) { return queue.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup parent) {
                final File f = queue.get(i);
                boolean active = (i == curIdx);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(act, 14), dp(act, 8), dp(act, 14), dp(act, 8));
                row.setBackgroundColor(active ? 0xFF2A1C12 : BG_DARK);

                TextView eqBars = new TextView(act);
                eqBars.setText(active ? "=" : "=");
                eqBars.setTextColor(active ? ORANGE : 0xFF666666);
                eqBars.setTextSize(15);
                eqBars.setWidth(dp(act, 20));
                row.addView(eqBars);

                final ImageView th = new ImageView(act);
                th.setScaleType(ImageView.ScaleType.CENTER_CROP);
                final String pth = f.getAbsolutePath();
                th.setTag(pth);
                row.addView(th, new LinearLayout.LayoutParams(dp(act, 46), dp(act, 46)));

                LinearLayout info = new LinearLayout(act);
                info.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                ilp.leftMargin = dp(act, 12);

                final TextView nm = new TextView(act);
                nm.setTextColor(active ? ORANGE : Color.WHITE);
                nm.setTextSize(13);
                nm.setMaxLines(1);
                nm.setEllipsize(TextUtils.TruncateAt.END);
                info.addView(nm);

                final TextView sub = new TextView(act);
                sub.setTextColor(0xFF9CA3AF);
                sub.setTextSize(11);
                sub.setMaxLines(1);
                info.addView(sub);
                row.addView(info, ilp);

                String key = (isPrivateMode ? "P:" : "N:") + pth;
                TrackMeta tm = META_CACHE.get(key);
                if (tm != null) {
                    nm.setText(tm.title);
                    sub.setText((tm.durMs > 0 ? (fmt(tm.durMs) + " • ") : "") + tm.artist);
                    th.setImageBitmap(makeRoundedBmp(tm.art, dp(act, 46), dp(act, 7)));
                } else {
                    nm.setText(isPrivateMode ? "Private Audio" : cleanFileName(f.getName()));
                    sub.setText(isPrivateMode ? "MyTube Locker" : "MyTube Music");
                    th.setImageBitmap(makeRoundedBmp(makeDefaultArt(f.getName(), isPrivateMode), dp(act, 46), dp(act, 7)));
                    META_POOL.submit(() -> {
                        final TrackMeta loaded = loadMetaSync(f, isPrivateMode);
                        final Bitmap rb = makeRoundedBmp(loaded.art, dp(act, 46), dp(act, 7));
                        MAIN.post(() -> {
                            if (pth.equals(th.getTag())) {
                                nm.setText(loaded.title);
                                sub.setText((loaded.durMs > 0 ? (fmt(loaded.durMs) + " • ") : "") + loaded.artist);
                                th.setImageBitmap(rb);
                            }
                        });
                    });
                }
                return row;
            }
        };
        lvQ.setAdapter(qAdapter);
        lvQ.setOnItemClickListener((p, v, pos, id) -> playAt(pos, null));
        root.addView(lvQ, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // === ACTIONS ===
        btnDown.setOnClickListener(v -> {
            dlg.dismiss();
            Toast.makeText(act, "Background & Dynamic Island mein chal raha hai", Toast.LENGTH_SHORT).show();
        });
        bRew.setOnClickListener(v -> seekDelta(-10000));
        bFwd.setOnClickListener(v -> seekDelta(10000));
        bPlay.setOnClickListener(v -> togglePlay());
        bPrev.setOnClickListener(v -> playPrev());
        bNext.setOnClickListener(v -> playNext());
        bShuf.setOnClickListener(v -> {
            shuffleOn = !shuffleOn;
            bShuf.setState("shuffle", shuffleOn ? ORANGE : 0xFFB5B5B5);
            savePrefs();
        });
        bRep.setOnClickListener(v -> {
            repeatMode = (repeatMode + 1) % 3;
            if (mp != null && prepared) { try { mp.setLooping(repeatMode == 2); } catch (Throwable ignored) {} }
            bRep.setState(repeatMode == 2 ? "repeat1" : "repeat", repeatMode > 0 ? ORANGE : 0xFFB5B5B5);
            savePrefs();
        });
        final int[] sleepOpts = {0, 10, 20, 30, 60};
        btnTimer.setOnClickListener(v -> {
            MAIN.removeCallbacks(sleepStopper);
            int idx = 0;
            for (int i = 0; i < sleepOpts.length; i++) if (sleepOpts[i] == sleepMinsActive) { idx = i; break; }
            sleepMinsActive = sleepOpts[(idx + 1) % sleepOpts.length];
            btnTimer.setState("timer", sleepMinsActive > 0 ? ORANGE : 0xFFE5E5E5);
            if (sleepMinsActive == 0) {
                Toast.makeText(act, "Sleep Timer band kar diya", Toast.LENGTH_SHORT).show();
            } else {
                MAIN.postDelayed(sleepStopper, sleepMinsActive * 60000L);
                Toast.makeText(act, sleepMinsActive + " min baad audio pause ho jayega", Toast.LENGTH_SHORT).show();
            }
        });

        // 3-Dot YMusic Overflow Menu
        btnMore.setOnClickListener(v -> {
            final List<String> opts = new ArrayList<>();
            if (onShare != null) opts.add("Share");
            opts.add("Search lyrics");
            opts.add(String.format(Locale.US, "Speed & pitch (%.2fx)", speedVal));
            opts.add("Equalizer & Bass");
            opts.add("Stable volume: " + (stableVol ? "ON" : "OFF"));
            opts.add("Audio focus: " + (focusEnabled ? "ON" : "OFF"));
            opts.add("Reload player");
            opts.add("Stop & Close");

            new AlertDialog.Builder(act)
                .setItems(opts.toArray(new String[0]), (di, which) -> {
                    String sel = opts.get(which);
                    if ("Share".equals(sel) && onShare != null) {
                        try { onShare.run(); } catch (Throwable ignored) {}
                    } else if ("Search lyrics".equals(sel)) {
                        try {
                            String q = Uri.encode((curTitle.isEmpty() ? file.getName() : curTitle) + " lyrics");
                            act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + q)));
                        } catch (Throwable ignored) {}
                    } else if (sel.startsWith("Speed")) {
                        showSpeedPitchDialog(act);
                    } else if (sel.startsWith("Equalizer")) {
                        showEqDialog(act);
                    } else if (sel.startsWith("Stable")) {
                        stableVol = !stableVol;
                        if (loud != null) { try { loud.setEnabled(stableVol); } catch (Throwable ignored) {} }
                        savePrefs();
                        Toast.makeText(act, "Stable Volume: " + (stableVol ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
                    } else if (sel.startsWith("Audio focus")) {
                        focusEnabled = !focusEnabled;
                        if (focusEnabled) requestFocus(); else abandonFocus();
                        savePrefs();
                        Toast.makeText(act, "Audio Focus: " + (focusEnabled ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
                    } else if ("Reload player".equals(sel)) {
                        playAt(curIdx, null);
                    } else if ("Stop & Close".equals(sel)) {
                        stopEngine();
                        dlg.dismiss();
                    }
                }).show();
        });

        final boolean[] dragging = {false};
        final boolean[] dlgClosed = {false};
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) { dragging[0] = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging[0] = false; syncSessionState(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (u && mp != null && prepared) { tvCur.setText(fmt(pr)); try { mp.seekTo(pr); } catch (Throwable ignored) {} }
            }
        });

        final Runnable refreshUi = () -> {
            if (dlgClosed[0]) return;
            tvTitle.setText(curTitle.isEmpty() ? cleanFileName(file.getName()) : curTitle);
            tvArtist.setText(curArtist);
            tvUpNext.setText("Up next  " + (curIdx + 1) + " / " + Math.max(1, queue.size()));
            boolean playing = (mp != null && prepared && mp.isPlaying());
            bPlay.setState(playing ? "pause" : "play", 0xFF161616);
            btnTimer.setState("timer", sleepMinsActive > 0 ? ORANGE : 0xFFE5E5E5);
            if (curArt != null) ivArt.setImageBitmap(makeRoundedBmp(curArt, dp(act, 118), dp(act, 14)));
            if (curBlurArt != null) ivBlur.setImageBitmap(curBlurArt);
            qAdapter.notifyDataSetChanged();
        };
        uiRefreshCb = refreshUi;
        refreshUi.run();

        final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (dlgClosed[0]) return;
                boolean playing = (mp != null && prepared && mp.isPlaying());
                wave.step(playing);
                if (mp != null && prepared && !dragging[0]) {
                    try {
                        int pos = mp.getCurrentPosition(), dur = mp.getDuration();
                        if (dur > 0) { seek.setMax(dur); seek.setProgress(pos); tvCur.setText(fmt(pos)); tvDur.setText(fmt(dur)); }
                        bPlay.setState(playing ? "pause" : "play", 0xFF161616);
                    } catch (Throwable ignored) {}
                }
                MAIN.postDelayed(this, 140);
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
            dlg.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        dlg.show();
    }
}
