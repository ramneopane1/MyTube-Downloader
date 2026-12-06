package com.clipflowapps.clipflowsaver;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class ShareBridge {
    private static ShareUrlListener sListener = null;
    private static BrowserCommandListener sBrowserListener = null;
    private static String sPendingUrl = null;
    private static String sPendingSniffed = null;
    private static volatile int sCancelAllGen = 0;
    private static final Set<Integer> sCancelledJobs = Collections.synchronizedSet(new HashSet<Integer>());

    public static synchronized void setListener(ShareUrlListener listener) { sListener = listener; }
    public static synchronized void setBrowserListener(BrowserCommandListener listener) { sBrowserListener = listener; }

    public static synchronized boolean dispatch(String url) {
        if (sListener != null) { sListener.onShareUrl(url); return true; }
        sPendingUrl = url;
        return false;
    }

    public static synchronized boolean dispatchBrowserCommand(String payloadJson) {
        if (sBrowserListener != null) { sBrowserListener.onBrowserCommand(payloadJson); return true; }
        sPendingSniffed = payloadJson;
        return false;
    }

    public static synchronized String consumePendingUrl() {
        String u = sPendingUrl; sPendingUrl = null; return u;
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
