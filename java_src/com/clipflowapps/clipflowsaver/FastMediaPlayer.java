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
    // [MYTUBE_HOOK:FMP_SEEK_STABILITY_FIELDS]
    private static final android.os.Handler FMP_SEEK_HANDLER = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.atomic.AtomicInteger fmpSeekSeq = new java.util.concurrent.atomic.AtomicInteger(0);
    private volatile long fmpLastSeekAt = 0L;
    private volatile int fmpTransientRetries = 0;
    private volatile long fmpLastRetryAt = 0L;
    // [MYTUBE_HOOK:FMP_V159_STALL_WATCHDOG_FIELDS]
    public volatile boolean fastStallFailover = false;
    private final java.util.concurrent.atomic.AtomicInteger fmpBufSeq = new java.util.concurrent.atomic.AtomicInteger(0);
    private final java.util.concurrent.atomic.AtomicInteger fmpFadeSeq = new java.util.concurrent.atomic.AtomicInteger(0);

    private void startSmoothAudioFadeIn(final ExoPlayer targetExo, final int steps, final long stepMs) {
        if (targetExo == null || videoMode) return;
        final int seq = fmpFadeSeq.incrementAndGet(), totalSteps = Math.max(2, steps);
        try {
            float full = Math.max(0.05f, Math.min(1.0f, (volLeft + volRight) * 0.5f));
            targetExo.setVolume(Math.min(0.08f, full * 0.15f));
        } catch (Throwable ignored) {}
        for (int i = 1; i <= totalSteps; i++) {
            final int si = i;
            mainHandler.postDelayed(() -> {
                if (fmpFadeSeq.get() != seq || !useExo || exo == null || exo != targetExo || videoMode) return;
                try {
                    float full = Math.max(0.0f, Math.min(1.0f, (volLeft + volRight) * 0.5f));
                    float t = (float) si / (float) totalSteps;
                    targetExo.setVolume(full * (t * t * (3f - 2f * t)));
                } catch (Throwable ignored) {}
            }, si * stepMs);
        }
    }

    public void updatePendingStartPos(long ms) {
        long v = Math.max(0L, ms);
        pendingStartPosMs = v;
        cachedPos = (int) v;
    }

    public long getLatestTargetPosMs() {
        if (pendingStartPosMs > 0L) return pendingStartPosMs;
        return Math.max(0L, (long) cachedPos);
    }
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
                .setBufferDurationsMs(15000, 55000, 150, 450)
                .setBackBuffer(25000, true)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
            : new DefaultLoadControl.Builder()
                .setBufferDurationsMs(20000, 60000, 100, 300)
                .setBackBuffer(45000, true)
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
                // [MYTUBE_HOOK:FMP_V159_BUF_WATCHDOG]
                final int _bSeq = fmpBufSeq.incrementAndGet();
                if (state == Player.STATE_BUFFERING && !videoMode && fastStallFailover && exo.getPlayWhenReady()) {
                    FMP_SEEK_HANDLER.postDelayed(() -> {
                        if (fmpBufSeq.get() != _bSeq) return;
                        ExoPlayer _act = videoMode ? sharedVideoExo : sharedAudioExo;
                        if (!useExo || exo == null || exo != _act || videoMode || !fastStallFailover) return;
                        try {
                            if (exo.getPlaybackState() == Player.STATE_BUFFERING && exo.getPlayWhenReady()) {
                                cachedPlaying = false;
                                OnErrorListener _l = errorListener;
                                if (_l != null) _l.onError(FastMediaPlayer.this, 1, -1004);
                            }
                        } catch (Throwable ignored) {}
                    }, 3000L);
                }
                    if (state == Player.STATE_READY) {
                        try {
                            long d = exo.getDuration();
                            if (d != C.TIME_UNSET && d >= 0) cachedDur = (int) d;
                            cachedSessionId = exo.getAudioSessionId();
                        } catch (Throwable ignored) {}
                        if (!exoPreparedFired) {
                            exoPreparedFired = true;
                            cachedPlaying = exo.getPlayWhenReady();
                            if (!videoMode && cachedPlaying) startSmoothAudioFadeIn(exo, 8, 30L);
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
                    // [MYTUBE_HOOK:FMP_ERR_SELF_HEAL]
                    StringBuilder _eb = new StringBuilder();
                    Throwable _cur = error;
                    int _dep = 0;
                    while (_cur != null && _dep < 5) {
                        if (_cur.getMessage() != null) _eb.append(_cur.getMessage()).append(' ');
                        _cur = _cur.getCause();
                        _dep++;
                    }
                    String _em = _eb.toString();
                    boolean _isHardHttp = (_em.contains("HTTP 403") || _em.contains("Response code: 403")) || _em.contains("HTTP 404") || _em.contains("HTTP 410");
                    long _now = android.os.SystemClock.elapsedRealtime();
                    if (!_isHardHttp && !fastStallFailover) {
                        // [MYTUBE_HOOK:FMP_NO_SILENT_DROP] always self-heal instead of stranding in IDLE
                        if ((_now - fmpLastRetryAt) > 6000L) fmpTransientRetries = 0;
                        if (fmpTransientRetries < 2) {
                            fmpTransientRetries++;
                            fmpLastRetryAt = _now;
                            final long _rPos = Math.max(0L, cachedPos > 0 ? (long) cachedPos : Math.max(0L, exo.getCurrentPosition()));
                            final int _rSeq = fmpSeekSeq.get();
                            FMP_SEEK_HANDLER.postDelayed(() -> {
                                if (fmpSeekSeq.get() != _rSeq) return;
                                ExoPlayer _act = videoMode ? sharedVideoExo : sharedAudioExo;
                                if (!useExo || exo == null || exo != _act) return;
                                try {
                                    exo.seekTo(_rPos);
                                    exo.setPlayWhenReady(true);
                                    exo.prepare();
                                } catch (Throwable ignored) {}
                            }, 120L);
                            return;
                        }
                    }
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
                final androidx.media3.datasource.DataSource.Factory dsf = new YoutubeRangeDataSourceFactory(hf, ua, extra, appCtx);

                MediaSource primary = new ProgressiveMediaSource.Factory(dsf).setLoadErrorHandlingPolicy(new androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy() { @Override public long getRetryDelayMsFor(androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo info) { String m = (info != null && info.exception != null && info.exception.getMessage() != null) ? info.exception.getMessage() : ""; if ((m.contains("HTTP 403") || m.contains("Response code: 403")) || m.contains("HTTP 404") || m.contains("HTTP 410")) return androidx.media3.common.C.TIME_UNSET; return super.getRetryDelayMsFor(info); } })
                    .createMediaSource(MediaItem.fromUri(pUri));
                MediaSource finalSrc = primary;
                if (pAud != null) {
                    MediaSource aSrc = new ProgressiveMediaSource.Factory(dsf).setLoadErrorHandlingPolicy(new androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy() { @Override public long getRetryDelayMsFor(androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo info) { String m = (info != null && info.exception != null && info.exception.getMessage() != null) ? info.exception.getMessage() : ""; if ((m.contains("HTTP 403") || m.contains("Response code: 403")) || m.contains("HTTP 404") || m.contains("HTTP 410")) return androidx.media3.common.C.TIME_UNSET; return super.getRetryDelayMsFor(info); } })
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
                exo.setVolume(isVid ? ((volLeft + volRight) * 0.5f) : Math.min(0.08f, ((volLeft + volRight) * 0.5f) * 0.15f));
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
                    if (!videoMode) startSmoothAudioFadeIn(exo, 4, 28L);
                    exo.play();
                }
            });
            return;
        }
        if (nativeMp != null) nativeMp.start();
    }

    public void pause() {
        fmpBufSeq.incrementAndGet();
        fmpFadeSeq.incrementAndGet();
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
        fmpBufSeq.incrementAndGet();
        fmpFadeSeq.incrementAndGet();
        fmpSeekSeq.incrementAndGet();
        fmpTransientRetries = 0;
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
        fmpBufSeq.incrementAndGet();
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
        // [MYTUBE_HOOK:FMP_SEEK_DEBOUNCE]
        final int target = Math.max(0, msec);
        if (useExo) {
            cachedPos = target;
            if (pendingStartPosMs > 0L) pendingStartPosMs = target;
            fmpLastSeekAt = android.os.SystemClock.elapsedRealtime();
            final int mySeq = fmpSeekSeq.incrementAndGet();
            FMP_SEEK_HANDLER.postDelayed(() -> {
                if (fmpSeekSeq.get() != mySeq) return;
                ExoPlayer active = videoMode ? sharedVideoExo : sharedAudioExo;
                if (!useExo || exo == null || exo != active) return;
                try {
                    boolean wasIdle = (exo.getPlaybackState() == Player.STATE_IDLE);
                    if (wasIdle) exo.prepare();
                    exo.seekTo(target);
                    if (wasIdle) exo.setPlayWhenReady(true);
                } catch (Throwable ignored) {}
            }, 80L);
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
                if (ip == 0 && cachedPos > 1000 && exo.getPlaybackState() == Player.STATE_IDLE) {
                    return cachedPos;
                }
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

    private static final class YoutubeRangeDataSourceFactory implements androidx.media3.datasource.DataSource.Factory {
        private final androidx.media3.datasource.DataSource.Factory fallback;
        private final String userAgent;
        private final java.util.Map<String, String> extraHeaders;
        private final android.content.Context appCtx;

        YoutubeRangeDataSourceFactory(androidx.media3.datasource.DataSource.Factory fb, String ua, java.util.Map<String, String> eh) { this(fb, ua, eh, null); }
        YoutubeRangeDataSourceFactory(androidx.media3.datasource.DataSource.Factory fb, String ua, java.util.Map<String, String> eh, android.content.Context ctx) {
            this.fallback = fb; this.userAgent = ua; this.extraHeaders = eh;
            this.appCtx = (ctx != null) ? ctx.getApplicationContext() : null;
        }

        @Override public androidx.media3.datasource.DataSource createDataSource() {
            return new YoutubeRangeDataSource(fallback, userAgent, extraHeaders, appCtx);
        }
    }

    private static final class YoutubeRangeDataSource implements androidx.media3.datasource.DataSource {
        private final androidx.media3.datasource.DataSource.Factory fallbackFactory;
        private final String userAgent;
        private final java.util.Map<String, String> extraHeaders;
        private final android.content.Context appCtx;
        private androidx.media3.datasource.TransferListener listener;
        private androidx.media3.datasource.DataSource delegate;

        private android.net.Uri uri;
        private String cacheKey;
        private java.net.HttpURLConnection conn;
        private java.io.InputStream chunkIn;
        private java.io.ByteArrayOutputStream teeBuf;
        private long teeBlockIdx = -1L, teeExpectedLen = -1L, curPos, reqRem, totalLen;
        private boolean isFirstChunk, fullStreamMode;

        YoutubeRangeDataSource(androidx.media3.datasource.DataSource.Factory fb, String ua, java.util.Map<String, String> eh, android.content.Context ctx) {
            this.fallbackFactory = fb; this.userAgent = ua; this.extraHeaders = eh;
            this.appCtx = (ctx != null) ? ctx.getApplicationContext() : null;
        }

        @Override
        public void addTransferListener(androidx.media3.datasource.TransferListener transferListener) {
            this.listener = transferListener;
            if (delegate != null && transferListener != null) {
                delegate.addTransferListener(transferListener);
            }
        }

        @Override
        public long open(androidx.media3.datasource.DataSpec dataSpec) throws java.io.IOException {
            close();
            this.uri = dataSpec.uri;
            String host = (uri != null && uri.getHost() != null) ? uri.getHost().toLowerCase() : "";
            String rPath = (uri != null && uri.getPath() != null) ? uri.getPath() : "";
            boolean isRangeTarget = host.contains("googlevideo.com") || host.contains("suno.ai") || (("127.0.0.1".equals(host) || "localhost".equals(host)) && rPath.startsWith("/proxy"));
            if (!isRangeTarget) {
                delegate = fallbackFactory.createDataSource();
                if (listener != null) delegate.addTransferListener(listener);
                return delegate.open(dataSpec);
            }
            this.curPos = dataSpec.position;
            this.reqRem = dataSpec.length;
            this.cacheKey = (appCtx != null) ? StreamDiskCache.computeStableKey(uri) : null;
            this.totalLen = (cacheKey != null) ? StreamDiskCache.getKnownTotalLen(appCtx, cacheKey) : -1L;
            this.isFirstChunk = true;
            this.fullStreamMode = false;

            if (!openNextChunk()) {
                return 0L;
            }
            if (dataSpec.length != androidx.media3.common.C.LENGTH_UNSET) {
                if (totalLen > 0L) {
                    long avail = Math.max(0L, totalLen - dataSpec.position);
                    return Math.min(dataSpec.length, avail);
                }
                return dataSpec.length;
            }
            if (totalLen > 0L) {
                return Math.max(0L, totalLen - dataSpec.position);
            }
            return androidx.media3.common.C.LENGTH_UNSET;
        }

        private boolean openNextChunk() throws java.io.IOException {
            closeChunk();
            if (reqRem == 0L) return false;
            if (totalLen > 0L && curPos >= totalLen) return false;

            // [MYTUBE_HOOK:FMP_CHUNK_SIZE]
            long chunkSize = (isFirstChunk && curPos == 0L) ? 262144L : 1048576L;
            boolean wasFirst = isFirstChunk;
            isFirstChunk = false;
            if (cacheKey != null && appCtx != null && totalLen > 0L) {
                java.io.InputStream cachedIn = StreamDiskCache.openBlockSlice(appCtx, cacheKey, curPos, totalLen);
                if (cachedIn != null) {
                    this.chunkIn = cachedIn;
                    long cb = curPos / StreamDiskCache.BLOCK_SIZE;
                    StreamDiskCache.prefetchBlockAsync(appCtx, cacheKey, uri, userAgent, extraHeaders, cb + 1L, totalLen);
                    StreamDiskCache.prefetchBlockAsync(appCtx, cacheKey, uri, userAgent, extraHeaders, cb + 2L, totalLen);
                    return true;
                }
            }
            long alignedEnd = -1L, blkIdxNow = curPos / StreamDiskCache.BLOCK_SIZE, blkStartNow = blkIdxNow * StreamDiskCache.BLOCK_SIZE;
            boolean canTeeBlock = false;
            if (cacheKey != null && appCtx != null && !(wasFirst && curPos == 0L)) {
                alignedEnd = blkStartNow + StreamDiskCache.BLOCK_SIZE - 1L;
                if ((reqRem <= 0L || (curPos + reqRem - 1L) >= alignedEnd) && curPos == blkStartNow) canTeeBlock = true;
            }
            if (reqRem > 0L && reqRem < chunkSize) chunkSize = reqRem;
            long endByte = (alignedEnd >= curPos) ? Math.min(curPos + chunkSize - 1L, alignedEnd) : (curPos + chunkSize - 1L);
            if (totalLen > 0L && endByte >= totalLen) endByte = totalLen - 1L;
            if (endByte < curPos) return false;

            String target = uri.toString();
            java.net.HttpURLConnection c = null;
            int code = -1;
            for (int hop = 0; hop < 5; hop++) {
                c = (java.net.HttpURLConnection) new java.net.URL(target).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(4000);
                c.setReadTimeout((target.contains("127.0.0.1") || target.contains("localhost")) ? 18000 : 10000);
            if (target.contains("127.0.0.1") || target.contains("localhost")) ProAudioPlayer.attachBridgeToken(c);
                if (userAgent != null && !userAgent.isEmpty()) {
                    c.setRequestProperty("User-Agent", userAgent);
                }
                if (extraHeaders != null) {
                    for (java.util.Map.Entry<String, String> e : extraHeaders.entrySet()) {
                        String k = e.getKey();
                        String v = e.getValue();
                        if (k == null || v == null) continue;
                        if (k.equalsIgnoreCase("Range") || k.equalsIgnoreCase("User-Agent") || k.equalsIgnoreCase("Host")) continue;
                        c.setRequestProperty(k, v);
                    }
                }
                c.setRequestProperty("Range", "bytes=" + curPos + "-" + endByte);
                code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    if (loc == null || loc.isEmpty()) throw new java.io.IOException("Redirect without location");
                    target = new java.net.URL(new java.net.URL(target), loc).toString();
                    continue;
                }
                break;
            }
            if (c == null) throw new java.io.IOException("No connection");
            if (code == 416) {
                c.disconnect();
                return false;
            }
            if (code != 206 && code != 200) {
                c.disconnect();
                throw new java.io.IOException("HTTP " + code);
            }
            String cr = c.getHeaderField("Content-Range");
            if (cr != null) {
                int slash = cr.lastIndexOf('/');
                if (slash != -1) {
                    try {
                        long t = Long.parseLong(cr.substring(slash + 1).trim());
                        if (t > 0L) totalLen = t;
                    } catch (Throwable ignored) {}
                }
            }
            if (code == 200) {
                fullStreamMode = true;
                long cl = c.getContentLengthLong();
                if (cl > 0L && totalLen <= 0L) totalLen = curPos + cl;
            }
            this.conn = c;
            this.chunkIn = c.getInputStream();
            if (cacheKey != null && appCtx != null && !fullStreamMode && StreamDiskCache.isCacheableLength(totalLen)) {
                StreamDiskCache.saveTotalLen(appCtx, cacheKey, totalLen);
                long expBlkLen = Math.min(StreamDiskCache.BLOCK_SIZE, totalLen - blkStartNow);
                if (canTeeBlock && expBlkLen > 0L && (endByte - curPos + 1L) == expBlkLen) {
                    this.teeBlockIdx = blkIdxNow; this.teeExpectedLen = expBlkLen;
                    this.teeBuf = new java.io.ByteArrayOutputStream((int) expBlkLen);
                }
                long p1 = (wasFirst && curPos == 0L) ? 0L : (blkIdxNow + 1L);
                StreamDiskCache.prefetchBlockAsync(appCtx, cacheKey, uri, userAgent, extraHeaders, p1, totalLen);
                StreamDiskCache.prefetchBlockAsync(appCtx, cacheKey, uri, userAgent, extraHeaders, p1 + 1L, totalLen);
            }
            return true;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws java.io.IOException {
            if (delegate != null) return delegate.read(buffer, offset, length);
            if (length == 0) return 0;
            if (reqRem == 0L) return androidx.media3.common.C.RESULT_END_OF_INPUT;
            for (int tries = 0; tries < 2; tries++) {
                if (chunkIn == null) {
                    if (fullStreamMode || !openNextChunk()) {
                        return androidx.media3.common.C.RESULT_END_OF_INPUT;
                    }
                }
                int toRead = length;
                if (reqRem > 0L && toRead > reqRem) toRead = (int) reqRem;
                int n = chunkIn.read(buffer, offset, toRead);
                if (n > 0) {
                    if (teeBuf != null) {
                        teeBuf.write(buffer, offset, n);
                        if (teeBuf.size() == (int) teeExpectedLen && cacheKey != null && appCtx != null) {
                            byte[] doneB = teeBuf.toByteArray(); long doneI = teeBlockIdx;
                            teeBuf = null; teeBlockIdx = -1L; teeExpectedLen = -1L;
                            StreamDiskCache.writeBlockAtomic(appCtx, cacheKey, doneI, doneB, doneB.length, totalLen);
                        }
                    }
                    curPos += n;
                    if (reqRem > 0L) reqRem -= n;
                    return n;
                }
                closeChunk();
                if (fullStreamMode) return androidx.media3.common.C.RESULT_END_OF_INPUT;
                if (totalLen > 0L && curPos >= totalLen) return androidx.media3.common.C.RESULT_END_OF_INPUT;
                if (reqRem == 0L) return androidx.media3.common.C.RESULT_END_OF_INPUT;
            }
            return androidx.media3.common.C.RESULT_END_OF_INPUT;
        }

        @Override
        public android.net.Uri getUri() {
            return (delegate != null) ? delegate.getUri() : uri;
        }

        @Override
        public java.util.Map<String, java.util.List<String>> getResponseHeaders() {
            if (delegate != null) return delegate.getResponseHeaders();
            return (conn != null && conn.getHeaderFields() != null) ? conn.getHeaderFields() : java.util.Collections.emptyMap();
        }

        private void closeChunk() {
            teeBuf = null; teeBlockIdx = -1L; teeExpectedLen = -1L;
            if (chunkIn != null) {
                try { chunkIn.close(); } catch (Throwable ignored) {}
                chunkIn = null;
            }
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
                conn = null;
            }
        }

        @Override
        public void close() throws java.io.IOException {
            if (delegate != null) {
                try { delegate.close(); } finally { delegate = null; }
            }
            closeChunk();
        }
    }

}
