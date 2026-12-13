package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public class MediaDeleteHelper {
    public static class Result {
        public int deletedCount = 0;
        public boolean awaitingSystemConfirm = false;
    }

    private static volatile long sChangeVersion = 1L;

    public static long getChangeVersion() {
        return sChangeVersion;
    }

    public static void bumpChangeVersion() {
        sChangeVersion++;
    }

    private static String altStoragePath(String abs) {
        if (abs == null) return "";
        if (abs.startsWith("/sdcard/")) return "/storage/emulated/0/" + abs.substring(8);
        if (abs.startsWith("/storage/emulated/0/")) return "/sdcard/" + abs.substring(20);
        return abs;
    }

    private static boolean isSystemDeleteEligible(Uri u) {
        if (u == null) return false;
        String s = u.toString();
        return s.contains("/video/") || s.contains("/images/") || s.contains("/audio/") || s.contains("/downloads/");
    }

    private static List<Uri> getMediaCollections() {
        List<Uri> list = new ArrayList<>();
        list.add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
        list.add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        list.add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
        if (Build.VERSION.SDK_INT >= 29) {
            list.add(MediaStore.Downloads.EXTERNAL_CONTENT_URI);
        }
        list.add(MediaStore.Files.getContentUri("external"));
        return list;
    }

    private static void collectMatches(
        ContentResolver cr,
        File target,
        boolean includeExactDuplicates,
        LinkedHashSet<Uri> outUris,
        LinkedHashSet<String> outPaths
    ) {
        if (cr == null || target == null) return;
        String abs = target.getAbsolutePath();
        String alt = altStoragePath(abs);
        String name = target.getName();
        long size = target.exists() ? target.length() : -1L;

        outPaths.add(abs);
        if (!alt.isEmpty()) outPaths.add(alt);

        for (Uri col : getMediaCollections()) {
            // 1. Exact path match
            try (Cursor c = cr.query(
                col,
                new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA},
                MediaStore.MediaColumns.DATA + "=? OR " + MediaStore.MediaColumns.DATA + "=?",
                new String[]{abs, alt},
                null
            )) {
                if (c != null) {
                    while (c.moveToNext()) {
                        outUris.add(ContentUris.withAppendedId(col, c.getLong(0)));
                        String dp = c.getString(1);
                        if (dp != null && !dp.isEmpty()) outPaths.add(dp);
                    }
                }
            } catch (Throwable ignored) {}

            // 2. Exact duplicate copy match (same display name AND exact same byte size > 0)
            if (includeExactDuplicates && name != null && !name.isEmpty() && size > 0L) {
                try (Cursor c2 = cr.query(
                    col,
                    new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA},
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.SIZE + "=?",
                    new String[]{name, String.valueOf(size)},
                    null
                )) {
                    if (c2 != null) {
                        while (c2.moveToNext()) {
                            outUris.add(ContentUris.withAppendedId(col, c2.getLong(0)));
                            String dp = c2.getString(1);
                            if (dp != null && !dp.isEmpty()) outPaths.add(dp);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    public static void cleanStaleMediaStoreEntry(Context ctx, File movedOrDeletedFile) {
        if (ctx == null || movedOrDeletedFile == null) return;
        ContentResolver cr = ctx.getContentResolver();
        LinkedHashSet<Uri> uris = new LinkedHashSet<>();
        LinkedHashSet<String> paths = new LinkedHashSet<>();
        collectMatches(cr, movedOrDeletedFile, false, uris, paths);
        for (Uri u : uris) {
            try { cr.delete(u, null, null); } catch (Throwable ignored) {}
        }
        if (!paths.isEmpty()) {
            try { MediaScannerConnection.scanFile(ctx, paths.toArray(new String[0]), null, null); } catch (Throwable ignored) {}
        }
        bumpChangeVersion();
    }

    public static Result deleteFilesPermanently(Activity act, List<File> files, int reqCode) {
        Result res = new Result();
        if (act == null || files == null || files.isEmpty()) return res;

        ContentResolver cr = act.getContentResolver();
        LinkedHashSet<Uri> pendingSysDel = new LinkedHashSet<>();
        LinkedHashSet<String> scanPaths = new LinkedHashSet<>();

        for (File target : files) {
            if (target == null) continue;
            LinkedHashSet<Uri> matchedUris = new LinkedHashSet<>();
            LinkedHashSet<String> matchedPaths = new LinkedHashSet<>();
            collectMatches(cr, target, true, matchedUris, matchedPaths);

            boolean anyDeleted = false;

            // Step A: Delete physical file(s) on disk
            for (String p : matchedPaths) {
                File f = new File(p);
                if (f.exists()) {
                    try {
                        if (f.delete()) anyDeleted = true;
                    } catch (Throwable ignored) {}
                }
            }

            // Step B: ALWAYS remove matching MediaStore rows so Gallery & VLC update immediately
            for (Uri u : matchedUris) {
                try {
                    int rows = cr.delete(u, null, null);
                    if (rows > 0) anyDeleted = true;
                } catch (Throwable t) {
                    if (isSystemDeleteEligible(u)) {
                        pendingSysDel.add(u);
                    }
                }
            }

            // Step C: If file still exists on disk (Android 11-14 Scoped Storage owned by another app), queue system delete prompt
            for (String p : matchedPaths) {
                File f = new File(p);
                if (f.exists()) {
                    for (Uri u : matchedUris) {
                        if (isSystemDeleteEligible(u)) pendingSysDel.add(u);
                    }
                }
            }

            if (anyDeleted || !target.exists()) {
                res.deletedCount++;
            }
            scanPaths.addAll(matchedPaths);
        }

        if (!scanPaths.isEmpty()) {
            try {
                MediaScannerConnection.scanFile(act, scanPaths.toArray(new String[0]), null, null);
            } catch (Throwable ignored) {}
        }
        bumpChangeVersion();

        if (!pendingSysDel.isEmpty() && Build.VERSION.SDK_INT >= 30) {
            try {
                PendingIntent pi = MediaStore.createDeleteRequest(cr, new ArrayList<>(pendingSysDel));
                act.startIntentSenderForResult(pi.getIntentSender(), reqCode, null, 0, 0, 0);
                res.awaitingSystemConfirm = true;
            } catch (Throwable ignored) {}
        }
        return res;
    }
}
