package com.clipflowapps.clipflowsaver;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class ShareBridge {
    private static ShareUrlListener sListener = null;
    private static BrowserCommandListener sBrowserListener = null;
    private static String sPendingUrl = null;
    private static String sPendingNonce = null;
    private static long sPendingTs = 0L;
    private static String sPendingSniffed = null;
    private static volatile int sCancelAllGen = 0;
    private static final Set<Integer> sCancelledJobs = Collections.synchronizedSet(new HashSet<Integer>());

    public static synchronized void setListener(ShareUrlListener listener) { sListener = listener; }
    public static synchronized void setBrowserListener(BrowserCommandListener listener) { sBrowserListener = listener; }

    public static synchronized boolean dispatch(String url) {
        long now = System.currentTimeMillis();
        return dispatch(url, now + "_s", now);
    }

    private static volatile boolean sSilentSharePending = false;
    private static volatile long sSilentSharePendingTs = 0L;
    private static String sSilentShareRelaunchedNonce = "";

    public static synchronized boolean hasPendingSilentShare() {
        if (!sSilentSharePending || sPendingUrl == null) return false;
        long age = System.currentTimeMillis() - sSilentSharePendingTs;
        if (age < 0L || age > 15000L) {
            sSilentSharePending = false;
            return false;
        }
        return true;
    }

    public static synchronized boolean retryDispatchPending() {
        if (!hasPendingSilentShare() || sListener == null) return false;
        String u = sPendingUrl;
        try {
            sPendingUrl = null;
            sPendingNonce = null;
            sPendingTs = 0L;
            sSilentSharePending = false;
            sListener.onShareUrl(u);
            return true;
        } catch (Throwable t) {
            android.util.Log.e("MyTubeShare", "retryDispatch err: " + t);
            sPendingUrl = u;
            sSilentSharePending = true;
            return false;
        }
    }

    public static synchronized String[] claimSilentShareRelaunch() {
        if (!hasPendingSilentShare()) return null;
        String n = (sPendingNonce != null) ? sPendingNonce : "";
        if (!n.isEmpty() && n.equals(sSilentShareRelaunchedNonce)) return null;
        sSilentShareRelaunchedNonce = n;
        return new String[]{sPendingUrl, n, String.valueOf(sPendingTs)};
    }

    public static synchronized boolean dispatch(String url, String nonce, long ts) {
        if (sListener != null) {
            try {
                sPendingUrl = null;
                sPendingNonce = null;
                sPendingTs = 0L;
                sSilentSharePending = false;
                sListener.onShareUrl(url);
                return true;
            } catch (Throwable t) {
                android.util.Log.e("MyTubeShare", "dispatch err: " + t);
            }
        }
        sPendingUrl = url;
        sPendingNonce = nonce;
        sPendingTs = ts;
        sSilentSharePending = true;
        sSilentSharePendingTs = System.currentTimeMillis();
        sSilentShareRelaunchedNonce = "";
        return false;
    }

    public static synchronized void clearPending() {
        sPendingUrl = null;
        sPendingNonce = null;
        sPendingTs = 0L;
        sSilentSharePending = false;
    }

    public static synchronized String consumePendingWithMeta() {
        String u = sPendingUrl;
        String n = sPendingNonce;
        long t = sPendingTs;
        sPendingUrl = null;
        sPendingNonce = null;
        sPendingTs = 0L;
        sSilentSharePending = false;
        if (u == null) return null;
        if (t > 0L && (System.currentTimeMillis() - t) > 25000L) return null;
        return (n != null ? n : "") + "|" + t + "|" + u;
    }

    public static synchronized boolean dispatchBrowserCommand(String payloadJson) {
        if (sBrowserListener != null) { try { sBrowserListener.onBrowserCommand(payloadJson); return true; } catch (Throwable ignored) {} }
        sPendingSniffed = payloadJson;
        return false;
    }

    public static synchronized String consumePendingUrl() {
        String u = sPendingUrl;
        long t = sPendingTs;
        sPendingUrl = null;
        sPendingNonce = null;
        sPendingTs = 0L;
        sSilentSharePending = false;
        if (u == null) return null;
        if (t > 0L && (System.currentTimeMillis() - t) > 25000L) return null;
        return u;
    }

    public static synchronized String consumePendingSniffed() {
        String p = sPendingSniffed; sPendingSniffed = null; return p;
    }

    public static int getCancelAllGen() { return sCancelAllGen; }
    private static final java.util.Set<Integer> sPausedJobs = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Integer, Boolean>());
    public static void togglePauseJob(int jobId) { Integer k = Integer.valueOf(jobId); if (!sPausedJobs.remove(k)) sPausedJobs.add(k); }
    public static boolean isJobPaused(int jobId) { return sPausedJobs.contains(Integer.valueOf(jobId)); }
    public static void clearPauseJob(int jobId) { sPausedJobs.remove(Integer.valueOf(jobId)); }
    public static void requestCancelAll() { sPausedJobs.clear(); sCancelAllGen++; }
    public static void requestCancelJob(int jobId) { sPausedJobs.remove(Integer.valueOf(jobId)); sCancelledJobs.add(jobId); }
    public static void clearJob(int jobId) { sPausedJobs.remove(Integer.valueOf(jobId)); sCancelledJobs.remove(jobId); }
    public static boolean isJobCancelled(int jobId, int startGen) {
        return (sCancelAllGen > startGen) || sCancelledJobs.contains(jobId);
    }
}
