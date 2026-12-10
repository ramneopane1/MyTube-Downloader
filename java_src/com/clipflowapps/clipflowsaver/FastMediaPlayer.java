package com.clipflowapps.clipflowsaver;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.TextureView;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import java.io.FileDescriptor;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public class FastMediaPlayer {

    public interface OnPreparedListener {
        void onPrepared(FastMediaPlayer mp);
    }

    public interface OnCompletionListener {
        void onCompletion(FastMediaPlayer mp);
    }

    public interface OnErrorListener {
        boolean onError(FastMediaPlayer mp, int what, int extra);
    }

    public interface OnVideoSizeListener {
        void onVideoSize(int width, int height);
    }

    public interface OnFirstFrameListener {
        void onFirstFrame();
    }

    private static ExoPlayer sharedAudioExo;
    private static Player.Listener sharedAudioListener;
    private static ExoPlayer sharedVideoExo;
    private static Player.Listener sharedVideoListener;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Context appCtx;
    private MediaPlayer nativeMp;
    private ExoPlayer exo;
    private Player.Listener myExoListener;
    private boolean useExo = false;

    private Uri pendingUri;
    private Uri pendingAudioUri;
    private Map<String, String> pendingHeaders;
    private long pendingStartPosMs = 0L;
    private boolean exoPreparedFired = false;
    private boolean videoMode = false;
    private TextureView activeTextureView;

    private boolean looping = false;
    private float volLeft = 1.0f;
    private float volRight = 1.0f;
    private float curSpeed = 1.0f;
    private float curPitch = 1.0f;
    private float appliedExoSpeed = 1.0f;
    private float appliedExoPitch = 1.0f;

    private volatile int cachedPos = 0;
    private volatile int cachedDur = 0;
    private volatile int cachedSessionId = 0;
    private volatile boolean cachedPlaying = false;
    private volatile int videoW = 16;
    private volatile int videoH = 9;

    private OnPreparedListener preparedListener;
    private OnCompletionListener completionListener;
    private OnErrorListener errorListener;
    private OnVideoSizeListener videoSizeListener;
    private OnFirstFrameListener firstFrameListener;

    public FastMediaPlayer() {
        this(null);
    }

    public FastMediaPlayer(Context ctx) {
        if (ctx != null) this.appCtx = ctx.getApplicationContext();
    }

    private boolean isMainThread() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    private void runOnMain(Runnable r) {
        if (isMainThread()) {
            r.run();
        } else {
            mainHandler.post(r);
        }
    }

    private MediaPlayer ensureNative() {
        if (nativeMp == null) {
            nativeMp = new MediaPlayer();
            wireNativeListeners();
        }
        return nativeMp;
    }

    private void wireNativeListeners() {
        if (nativeMp == null) return;
        nativeMp.setOnPreparedListener(p -> {
            if (useExo) return;
            OnPreparedListener l = preparedListener;
            if (l != null) l.onPrepared(FastMediaPlayer.this);
        });
        nativeMp.setOnCompletionListener(p -> {
            if (useExo) return;
            OnCompletionListener l = completionListener;
            if (l != null) l.onCompletion(FastMediaPlayer.this);
        });
        nativeMp.setOnErrorListener((p, w, e) -> {
            if (useExo) return true;
            OnErrorListener l = errorListener;
            return l != null && l.onError(FastMediaPlayer.this, w, e);
        });
    }

    private ExoPlayer buildSharedExo(boolean forVideo) {
        DefaultLoadControl lc = forVideo
            ? new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 50000, 150, 450)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
            : new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 45000, 100, 300)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();
        ExoPlayer p = new ExoPlayer.Builder(appCtx)
            .setLoadControl(lc)
            .build();
        androidx.media3.common.AudioAttributes aa = new androidx.media3.common.AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build();
        p.setAudioAttributes(aa, false);
        p.setWakeMode(C.WAKE_MODE_NETWORK);
        p.setSeekParameters(SeekParameters.CLOSEST_SYNC);
        return p;
    }

    private void ensureExo(boolean forVideo) {
        if (appCtx == null) return;
        if (myExoListener == null) {
            myExoListener = new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int state) {
                    ExoPlayer active = videoMode ? sharedVideoExo : sharedAudioExo;
                    if (exo == null || !useExo || exo != active) return;
                    if (state == Player.STATE_READY) {
                        try {
                            long d = exo.getDuration();
                            if (d != C.TIME_UNSET && d >= 0) cachedDur = (int) d;
                            cachedSessionId = exo.getAudioSessionId();
                        } catch (Throwable ignored) {}
                        if (!exoPreparedFired) {
                            exoPreparedFired = true;
                            cachedPlaying = exo.getPlayWhenReady();
                            OnPreparedListener l = preparedListener;
                            if (l != null) l.onPrepared(FastMediaPlayer.this);
                        }
                    } else if (state == Player.STATE_ENDED) {
                        cachedPlaying = false;
                        OnCompletionListener l = completionListener;
                        if (l != null) l.onCompletion(FastMediaPlayer.this);
                    }
                }

                @Override
                public void onRenderedFirstFrame() {
                    ExoPlayer active = videoMode ? sharedVideoExo : sharedAudioExo;
                    if (!useExo || !videoMode || exo != active) return;
                    OnFirstFrameListener l = firstFrameListener;
                    if (l != null) l.onFirstFrame();
                }

                @Override
                public void onVideoSizeChanged(VideoSize vs) {
                    if (vs != null && vs.width > 0 && vs.height > 0) {
                        videoW = vs.width;
                        videoH = vs.height;
                        OnVideoSizeListener l = videoSizeListener;
                        if (l != null) l.onVideoSize(vs.width, vs.height);
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    ExoPlayer active = videoMode ? sharedVideoExo : sharedAudioExo;
                    if (!useExo || exo != active) return;
                    cachedPlaying = false;
                    OnErrorListener l = errorListener;
                    int code = (error != null) ? error.errorCode : -1;
                    if (l != null) l.onError(FastMediaPlayer.this, 1, code);
                }
            };
        }

        if (forVideo) {
            if (sharedAudioExo != null) {
                try { sharedAudioExo.pause(); } catch (Throwable ignored) {}
            }
            if (sharedVideoExo == null) sharedVideoExo = buildSharedExo(true);
            if (sharedVideoListener != null && sharedVideoListener != myExoListener) {
                try { sharedVideoExo.removeListener(sharedVideoListener); } catch (Throwable ignored) {}
                sharedVideoListener = null;
            }
            if (sharedVideoListener != myExoListener) {
                sharedVideoExo.addListener(myExoListener);
                sharedVideoListener = myExoListener;
            }
            exo = sharedVideoExo;
        } else {
            if (sharedVideoExo != null) {
                try { sharedVideoExo.pause(); } catch (Throwable ignored) {}
            }
            if (sharedAudioExo == null) sharedAudioExo = buildSharedExo(false);
            if (sharedAudioListener != null && sharedAudioListener != myExoListener) {
                try { sharedAudioExo.removeListener(sharedAudioListener); } catch (Throwable ignored) {}
                sharedAudioListener = null;
            }
            if (sharedAudioListener != myExoListener) {
                sharedAudioExo.addListener(myExoListener);
                sharedAudioListener = myExoListener;
            }
            exo = sharedAudioExo;
        }
    }

    public void setOnPreparedListener(OnPreparedListener l) {
        this.preparedListener = l;
        if (nativeMp != null) wireNativeListeners();
    }

    public void setOnCompletionListener(OnCompletionListener l) {
        this.completionListener = l;
        if (nativeMp != null) wireNativeListeners();
    }

    public void setOnErrorListener(OnErrorListener l) {
        this.errorListener = l;
        if (nativeMp != null) wireNativeListeners();
    }

    public void setOnVideoSizeListener(OnVideoSizeListener l) {
        this.videoSizeListener = l;
    }

    public void setOnFirstFrameListener(OnFirstFrameListener l) {
        this.firstFrameListener = l;
    }

    public boolean isVideoMode() {
        return videoMode;
    }

    public int getVideoWidth() {
        return videoW;
    }

    public int getVideoHeight() {
        return videoH;
    }

    public void setVideoTextureView(final TextureView tv) {
        this.activeTextureView = tv;
        runOnMain(() -> {
            ensureExo(true);
            if (sharedVideoExo != null) {
                try {
                    if (tv != null) sharedVideoExo.setVideoTextureView(tv);
                    else sharedVideoExo.clearVideoSurface();
                } catch (Throwable ignored) {}
            }
        });
    }

    public void clearVideoTextureView(final TextureView tv) {
        if (activeTextureView == tv) activeTextureView = null;
        runOnMain(() -> {
            if (sharedVideoExo != null) {
                try {
                    if (tv != null) sharedVideoExo.clearVideoTextureView(tv);
                    else sharedVideoExo.clearVideoSurface();
                } catch (Throwable ignored) {}
            }
        });
    }

    public void setVideoDataSource(Context ctx, Uri videoUri, Uri audioUri, Map<String, String> headers, long startPosMs) throws IOException {
        if (ctx != null) this.appCtx = ctx.getApplicationContext();
        useExo = true;
        videoMode = true;
        pendingUri = videoUri;
        pendingAudioUri = audioUri;
        pendingHeaders = (headers != null) ? new HashMap<>(headers) : null;
        pendingStartPosMs = Math.max(0L, startPosMs);
    }

    public void setDataSourceWithStart(Context ctx, Uri uri, Map<String, String> headers, long startPosMs) throws IOException {
        setDataSource(ctx, uri, headers);
        pendingStartPosMs = Math.max(0L, startPosMs);
    }

    public void setAudioAttributes(AudioAttributes attrs) {
        if (!useExo && nativeMp != null && Build.VERSION.SDK_INT >= 21 && attrs != null) {
            try { nativeMp.setAudioAttributes(attrs); } catch (Throwable ignored) {}
        }
    }

    @SuppressWarnings("deprecation")
    public void setAudioStreamType(int streamtype) {
        if (!useExo && nativeMp != null) {
            try { nativeMp.setAudioStreamType(streamtype); } catch (Throwable ignored) {}
        }
    }

    public void setWakeMode(Context ctx, int mode) {
        if (ctx != null && appCtx == null) appCtx = ctx.getApplicationContext();
        if (useExo) {
            runOnMain(() -> {
                if (exo != null) {
                    try { exo.setWakeMode(C.WAKE_MODE_NETWORK); } catch (Throwable ignored) {}
                }
            });
        } else if (nativeMp != null && ctx != null) {
            try { nativeMp.setWakeMode(ctx, mode); } catch (Throwable ignored) {}
        }
    }

    private void stopAllExoForLocal() {
        runOnMain(() -> {
            if (sharedAudioExo != null) {
                try { sharedAudioExo.stop(); } catch (Throwable ignored) {}
            }
            if (sharedVideoExo != null) {
                try { sharedVideoExo.stop(); } catch (Throwable ignored) {}
            }
        });
    }

    public void setDataSource(Context ctx, Uri uri, Map<String, String> headers) throws IOException {
        if (ctx != null) this.appCtx = ctx.getApplicationContext();
        String scheme = (uri != null && uri.getScheme() != null) ? uri.getScheme().toLowerCase() : "";
        if ((scheme.equals("http") || scheme.equals("https")) && this.appCtx != null) {
            useExo = true;
            videoMode = false;
            pendingUri = uri;
            pendingAudioUri = null;
            pendingHeaders = (headers != null) ? new HashMap<>(headers) : null;
            pendingStartPosMs = 0L;
            return;
        }
        useExo = false;
        videoMode = false;
        pendingUri = null;
        pendingAudioUri = null;
        pendingHeaders = null;
        pendingStartPosMs = 0L;
        stopAllExoForLocal();
        ensureNative().setDataSource(ctx, uri, headers);
    }

    public void setDataSource(String path) throws IOException {
        if (path != null && (path.startsWith("http://") || path.startsWith("https://")) && this.appCtx != null) {
            useExo = true;
            videoMode = false;
            pendingUri = Uri.parse(path);
            pendingAudioUri = null;
            pendingHeaders = null;
            pendingStartPosMs = 0L;
            return;
        }
        useExo = false;
        videoMode = false;
        pendingUri = null;
        pendingAudioUri = null;
        pendingHeaders = null;
        pendingStartPosMs = 0L;
        stopAllExoForLocal();
        ensureNative().setDataSource(path);
    }

    public void setDataSource(FileDescriptor fd) throws IOException {
        useExo = false;
        videoMode = false;
        pendingUri = null;
        pendingAudioUri = null;
        pendingHeaders = null;
        pendingStartPosMs = 0L;
        stopAllExoForLocal();
        ensureNative().setDataSource(fd);
    }

    public void prepareAsync() {
        if (useExo) {
            final boolean isVid = videoMode;
            final Uri pUri = pendingUri;
            final Uri pAud = pendingAudioUri;
            final Map<String, String> pHdrs = pendingHeaders;
            final long startMs = pendingStartPosMs;
            runOnMain(() -> {
                if (pUri == null || appCtx == null) return;
                exoPreparedFired = false;
                cachedPos = (int) startMs;
                cachedDur = 0;
                cachedPlaying = true;
                ensureExo(isVid);
                if (exo == null) return;
                String ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/129.0.0.0 Safari/537.36";
                if (pHdrs != null && pHdrs.get("User-Agent") != null && !pHdrs.get("User-Agent").isEmpty()) ua = pHdrs.get("User-Agent");
                Map<String, String> extra = new HashMap<>();
                if (pHdrs != null) {
                    for (Map.Entry<String, String> en : pHdrs.entrySet()) {
                        if (en.getKey() == null || en.getValue() == null) continue;
                        if ("user-agent".equalsIgnoreCase(en.getKey())) {
                            if (!en.getValue().isEmpty()) ua = en.getValue();
                        } else {
                            extra.put(en.getKey(), en.getValue());
                        }
                    }
                }
                DefaultHttpDataSource.Factory hf = new DefaultHttpDataSource.Factory()
                    .setUserAgent(ua)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(4000)
                    .setReadTimeoutMs(15000);
                if (!extra.isEmpty()) hf.setDefaultRequestProperties(extra);

                MediaSource primary = new ProgressiveMediaSource.Factory(hf)
                    .createMediaSource(MediaItem.fromUri(pUri));
                MediaSource finalSrc = primary;
                if (pAud != null) {
                    MediaSource aSrc = new ProgressiveMediaSource.Factory(hf)
                        .createMediaSource(MediaItem.fromUri(pAud));
                    finalSrc = new MergingMediaSource(primary, aSrc);
                }

                if (isVid && activeTextureView != null) {
                    try { exo.setVideoTextureView(activeTextureView); } catch (Throwable ignored) {}
                }

                if (startMs > 0L) {
                    exo.setMediaSource(finalSrc, startMs);
                } else {
                    exo.setMediaSource(finalSrc, true);
                }
                exo.setRepeatMode(looping ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
                exo.setVolume((volLeft + volRight) * 0.5f);
                if (Math.abs(curSpeed - 1.0f) > 0.005f || Math.abs(curPitch - 1.0f) > 0.005f
                    || Math.abs(appliedExoSpeed - 1.0f) > 0.005f || Math.abs(appliedExoPitch - 1.0f) > 0.005f) {
                    exo.setPlaybackParameters(new PlaybackParameters(curSpeed, curPitch));
                    appliedExoSpeed = curSpeed;
                    appliedExoPitch = curPitch;
                }
                exo.setPlayWhenReady(true);
                exo.prepare();
            });
            return;
        }
        ensureNative().prepareAsync();
    }

    public void start() {
        if (useExo) {
            cachedPlaying = true;
            runOnMain(() -> {
                if (exo != null && !exo.getPlayWhenReady()) {
                    exo.play();
                }
            });
            return;
        }
        if (nativeMp != null) nativeMp.start();
    }

    public void pause() {
        if (useExo) {
            cachedPlaying = false;
            runOnMain(() -> {
                if (exo != null) exo.pause();
            });
            return;
        }
        if (nativeMp != null) nativeMp.pause();
    }

    public void stop() {
        if (useExo) {
            cachedPlaying = false;
            runOnMain(() -> {
                if (exo != null) exo.stop();
            });
            return;
        }
        if (nativeMp != null) nativeMp.stop();
    }

    public void reset() {
        preparedListener = null;
        completionListener = null;
        errorListener = null;
        firstFrameListener = null;
        pendingUri = null;
        pendingAudioUri = null;
        pendingHeaders = null;
        pendingStartPosMs = 0L;
        exoPreparedFired = false;
        videoMode = false;
        cachedPos = 0;
        cachedDur = 0;
        cachedPlaying = false;
        if (exo != null) {
            final ExoPlayer eRef = exo;
            final Player.Listener lRef = myExoListener;
            runOnMain(() -> {
                if (eRef != null && (sharedAudioListener == lRef || sharedVideoListener == lRef)) {
                    try { eRef.pause(); } catch (Throwable ignored) {}
                }
            });
        }
        if (nativeMp != null) {
            try { nativeMp.reset(); } catch (Throwable ignored) {}
        }
    }

    public void release() {
        preparedListener = null;
        completionListener = null;
        errorListener = null;
        firstFrameListener = null;
        videoMode = false;
        cachedPlaying = false;
        final Player.Listener lRef = myExoListener;
        exo = null;
        runOnMain(() -> {
            if (lRef != null && sharedAudioExo != null && sharedAudioListener == lRef) {
                try { sharedAudioExo.removeListener(lRef); } catch (Throwable ignored) {}
                sharedAudioListener = null;
                try { sharedAudioExo.stop(); } catch (Throwable ignored) {}
            }
            if (lRef != null && sharedVideoExo != null && sharedVideoListener == lRef) {
                try { sharedVideoExo.removeListener(lRef); } catch (Throwable ignored) {}
                sharedVideoListener = null;
                try { sharedVideoExo.stop(); } catch (Throwable ignored) {}
            }
        });
        if (nativeMp != null) {
            try { nativeMp.release(); } catch (Throwable ignored) {}
            nativeMp = null;
        }
    }

    public void seekTo(int msec) {
        final int target = Math.max(0, msec);
        if (useExo) {
            cachedPos = target;
            runOnMain(() -> {
                if (exo != null) exo.seekTo(target);
            });
            return;
        }
        if (nativeMp != null) nativeMp.seekTo(target);
    }

    public boolean isPlaying() {
        if (useExo) {
            if (exo != null && isMainThread()) {
                int st = exo.getPlaybackState();
                boolean p = exo.getPlayWhenReady() && st != Player.STATE_ENDED && st != Player.STATE_IDLE;
                cachedPlaying = p;
                return p;
            }
            return cachedPlaying;
        }
        return nativeMp != null && nativeMp.isPlaying();
    }

    public int getCurrentPosition() {
        if (useExo) {
            if (exo != null && isMainThread()) {
                long pos = exo.getCurrentPosition();
                int ip = pos < 0 ? 0 : (int) pos;
                cachedPos = ip;
                return ip;
            }
            return cachedPos;
        }
        return nativeMp != null ? nativeMp.getCurrentPosition() : 0;
    }

    public int getDuration() {
        if (useExo) {
            if (exo != null && isMainThread()) {
                long d = exo.getDuration();
                int id = (d == C.TIME_UNSET || d < 0) ? 0 : (int) d;
                if (id > 0) cachedDur = id;
                return id;
            }
            return cachedDur;
        }
        return nativeMp != null ? nativeMp.getDuration() : 0;
    }

    public int getAudioSessionId() {
        if (useExo) {
            if (exo != null && isMainThread()) {
                try {
                    cachedSessionId = exo.getAudioSessionId();
                    return cachedSessionId;
                } catch (Throwable ignored) {}
            }
            return cachedSessionId;
        }
        return nativeMp != null ? nativeMp.getAudioSessionId() : 0;
    }

    public void setLooping(boolean looping) {
        this.looping = looping;
        if (useExo) {
            runOnMain(() -> {
                if (exo != null) exo.setRepeatMode(looping ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            });
            return;
        }
        if (nativeMp != null) nativeMp.setLooping(looping);
    }

    public void setVolume(float leftVolume, float rightVolume) {
        this.volLeft = leftVolume;
        this.volRight = rightVolume;
        if (useExo) {
            final float v = Math.max(0f, Math.min(1f, (leftVolume + rightVolume) * 0.5f));
            runOnMain(() -> {
                if (exo != null) exo.setVolume(v);
            });
            return;
        }
        if (nativeMp != null) nativeMp.setVolume(leftVolume, rightVolume);
    }

    public PlaybackParams getPlaybackParams() {
        if (!useExo && nativeMp != null && Build.VERSION.SDK_INT >= 23) {
            return nativeMp.getPlaybackParams();
        }
        PlaybackParams pp = new PlaybackParams();
        pp.setSpeed(curSpeed);
        pp.setPitch(curPitch);
        return pp;
    }

    public void setPlaybackParams(PlaybackParams params) {
        if (Build.VERSION.SDK_INT < 23 || params == null) return;
        try {
            float s = params.getSpeed();
            if (s > 0f) curSpeed = s;
        } catch (Throwable ignored) {}
        try {
            float p = params.getPitch();
            if (p > 0f) curPitch = p;
        } catch (Throwable ignored) {}
        if (useExo) {
            if (Math.abs(curSpeed - appliedExoSpeed) < 0.005f && Math.abs(curPitch - appliedExoPitch) < 0.005f) {
                return;
            }
            final float sp = curSpeed;
            final float pi = curPitch;
            appliedExoSpeed = sp;
            appliedExoPitch = pi;
            runOnMain(() -> {
                if (exo != null) exo.setPlaybackParameters(new PlaybackParameters(sp, pi));
            });
            return;
        }
        if (nativeMp != null) nativeMp.setPlaybackParams(params);
    }
}
