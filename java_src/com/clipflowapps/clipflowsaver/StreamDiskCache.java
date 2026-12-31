package com.clipflowapps.clipflowsaver;

import android.content.Context;
import android.net.Uri;
import android.util.LruCache;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

public class StreamDiskCache {
    public static final long BLOCK_SIZE = 1048576L;
    private static final long MAX_CACHE_BYTES = 200L * 1024L * 1024L;
    private static final long MAX_CACHEABLE_MEDIA_LEN = 90L * 1024L * 1024L;
    private static final int MAX_RAM_BYTES = 16 * 1024 * 1024;
    private static final LruCache<String, byte[]> RAM_BLOCKS = new LruCache<String, byte[]>(MAX_RAM_BYTES) {
        @Override protected int sizeOf(String k, byte[] v) { return (v != null) ? v.length : 0; }
    };
    private static final ExecutorService PREFETCH_POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "mt-stream-prefetch");
        t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final ConcurrentHashMap<String, Boolean> IN_FLIGHT = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> LEN_MEM = new ConcurrentHashMap<>();
    private static volatile long sLastPruneMs = 0L;

    public static void clearRamCache() {
        try { RAM_BLOCKS.evictAll(); } catch (Throwable ignored) {}
    }

    private static File cacheDir(Context ctx) {
        if (ctx == null) return null;
        File d = new File(ctx.getApplicationContext().getCacheDir(), "mt_stream_cache");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static String sha1Hex(String s) {
        try {
            byte[] dig = MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            return sb.toString().substring(0, 20);
        } catch (Throwable t) { return String.valueOf(s.hashCode() & 0x7FFFFFFF); }
    }

    public static String computeStableKey(Uri uri) {
        if (uri == null) return null;
        try {
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.US) : "";
            String path = uri.getPath() != null ? uri.getPath() : "";
            if (("127.0.0.1".equals(host) || "localhost".equals(host)) && path.startsWith("/proxy")) {
                String inner = uri.getQueryParameter("u");
                if (inner == null || inner.isEmpty()) inner = uri.getQueryParameter("url");
                if (inner != null && inner.startsWith("http")) {
                    String k = computeStableKey(Uri.parse(inner));
                    if (k != null) return k;
                }
                String vid = uri.getQueryParameter("vid");
                if (vid == null || vid.isEmpty()) vid = uri.getQueryParameter("id");
                String itag = uri.getQueryParameter("itag"), clen = uri.getQueryParameter("clen");
                if (vid != null && !vid.isEmpty() && itag != null && !itag.isEmpty() && clen != null && !clen.isEmpty())
                    return "px_" + sha1Hex("px:" + vid + ":" + itag + ":" + clen);
                return null;
            }
            if (host.contains("googlevideo.com")) {
                String id = uri.getQueryParameter("id"), itag = uri.getQueryParameter("itag"), clen = uri.getQueryParameter("clen");
                if (id != null && !id.isEmpty() && itag != null && !itag.isEmpty() && clen != null && !clen.isEmpty())
                    return "gv_" + sha1Hex("gv:" + id + ":" + itag + ":" + clen);
                return null;
            }
            if (host.contains("suno.ai") && path.length() > 6) return "sn_" + sha1Hex(host + path);
        } catch (Throwable ignored) {}
        return null;
    }

    public static boolean isCacheableLength(long totalLen) {
        return totalLen > 0L && totalLen <= MAX_CACHEABLE_MEDIA_LEN;
    }

    public static long getKnownTotalLen(Context ctx, String key) {
        if (ctx == null || key == null) return -1L;
        Long mem = LEN_MEM.get(key);
        if (mem != null && mem > 0L) return mem;
        File dir = cacheDir(ctx);
        if (dir == null) return -1L;
        File mf = new File(dir, key + ".len");
        if (!mf.isFile()) return -1L;
        try (BufferedReader br = new BufferedReader(new FileReader(mf))) {
            String ln = br.readLine();
            if (ln != null) { long v = Long.parseLong(ln.trim()); if (v > 0L) { LEN_MEM.put(key, v); return v; } }
        } catch (Throwable ignored) {}
        return -1L;
    }

    public static void saveTotalLen(Context ctx, String key, long totalLen) {
        if (ctx == null || key == null || !isCacheableLength(totalLen)) return;
        Long prev = LEN_MEM.put(key, totalLen);
        if (prev != null && prev == totalLen) return;
        File dir = cacheDir(ctx); if (dir == null) return;
        File mf = new File(dir, key + ".len"), tmp = new File(dir, key + ".len.tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(String.valueOf(totalLen).getBytes("UTF-8")); fos.flush();
            if (!tmp.renameTo(mf)) {
                try (FileOutputStream f2 = new FileOutputStream(mf)) { f2.write(String.valueOf(totalLen).getBytes("UTF-8")); }
                tmp.delete();
            }
        } catch (Throwable ignored) { try { tmp.delete(); } catch (Throwable ignored2) {} }
    }

    public static File getBlockFile(Context ctx, String key, long blockIdx) {
        File dir = cacheDir(ctx);
        return (dir == null || key == null || blockIdx < 0L) ? null : new File(dir, key + "_b" + blockIdx + ".blk");
    }

    public static boolean hasCompleteBlock(Context ctx, String key, long blockIdx, long totalLen) {
        if (ctx == null || key == null || !isCacheableLength(totalLen)) return false;
        long start = blockIdx * BLOCK_SIZE;
        if (start >= totalLen) return false;
        long exp = Math.min(BLOCK_SIZE, totalLen - start);
        byte[] ram = RAM_BLOCKS.get(key + ":" + blockIdx);
        if (ram != null && ram.length == (int) exp) return true;
        File f = getBlockFile(ctx, key, blockIdx);
        return f != null && f.isFile() && f.length() == exp;
    }

    public static InputStream openBlockSlice(Context ctx, String key, long pos, long totalLen) {
        if (ctx == null || key == null || pos < 0L || !isCacheableLength(totalLen) || pos >= totalLen) return null;
        long blockIdx = pos / BLOCK_SIZE, start = blockIdx * BLOCK_SIZE, exp = Math.min(BLOCK_SIZE, totalLen - start);
        int off = (int) (pos - start);
        if (off < 0 || off >= (int) exp) return null;
        String rk = key + ":" + blockIdx;
        byte[] ram = RAM_BLOCKS.get(rk);
        if (ram != null && ram.length == (int) exp) return new ByteArrayInputStream(ram, off, ram.length - off);
        File f = getBlockFile(ctx, key, blockIdx);
        if (f == null || !f.isFile() || f.length() != exp) return null;
        try {
            f.setLastModified(System.currentTimeMillis());
            byte[] buf = new byte[(int) exp]; int got = 0;
            try (FileInputStream fis = new FileInputStream(f)) {
                while (got < buf.length) { int r = fis.read(buf, got, buf.length - got); if (r <= 0) break; got += r; }
            }
            if (got == buf.length) { RAM_BLOCKS.put(rk, buf); return new ByteArrayInputStream(buf, off, buf.length - off); }
        } catch (Throwable ignored) {}
        return null;
    }

    public static void writeBlockAtomic(Context ctx, String key, long blockIdx, byte[] data, int len, long totalLen) {
        if (ctx == null || key == null || data == null || len <= 0 || !isCacheableLength(totalLen)) return;
        long exp = Math.min(BLOCK_SIZE, totalLen - (blockIdx * BLOCK_SIZE));
        if ((long) len != exp) return;
        byte[] copy = (data.length == len) ? data : Arrays.copyOf(data, len);
        RAM_BLOCKS.put(key + ":" + blockIdx, copy);
        File dst = getBlockFile(ctx, key, blockIdx);
        if (dst == null || (dst.isFile() && dst.length() == exp)) return;
        File tmp = new File(dst.getParentFile(), dst.getName() + "." + Thread.currentThread().getId() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(copy, 0, len); fos.flush();
            if (!tmp.renameTo(dst)) tmp.delete();
            else { saveTotalLen(ctx, key, totalLen); schedulePruneIfNeeded(ctx); }
        } catch (Throwable ignored) { try { tmp.delete(); } catch (Throwable ignored2) {} }
    }

    public static void prefetchBlockAsync(final Context ctx, final String key, final Uri uri, final String ua,
            final Map<String, String> hdrs, final long blockIdx, final long knownTotalLen) {
        if (ctx == null || key == null || uri == null || blockIdx < 0L) return;
        long tLen = knownTotalLen > 0L ? knownTotalLen : getKnownTotalLen(ctx, key);
        if (tLen > 0L && (!isCacheableLength(tLen) || blockIdx * BLOCK_SIZE >= tLen || hasCompleteBlock(ctx, key, blockIdx, tLen))) return;
        final String fk = key + ":" + blockIdx;
        if (IN_FLIGHT.putIfAbsent(fk, Boolean.TRUE) != null) return;
        final Context appCtx = ctx.getApplicationContext();
        final long sByte = blockIdx * BLOCK_SIZE, eByte = (tLen > 0L) ? Math.min(tLen - 1L, sByte + BLOCK_SIZE - 1L) : (sByte + BLOCK_SIZE - 1L);
        if (eByte < sByte) { IN_FLIGHT.remove(fk); return; }
        try {
            PREFETCH_POOL.execute(() -> {
                HttpURLConnection c = null;
                try {
                    String target = uri.toString(); int code = -1;
                    for (int hop = 0; hop < 5; hop++) {
                        c = (HttpURLConnection) new URL(target).openConnection();
                        c.setInstanceFollowRedirects(false); c.setConnectTimeout(4500); c.setReadTimeout(12000);
                        if (target.contains("127.0.0.1") || target.contains("localhost")) ProAudioPlayer.attachBridgeToken(c);
                        if (ua != null && !ua.isEmpty()) c.setRequestProperty("User-Agent", ua);
                        if (hdrs != null) {
                            for (Map.Entry<String, String> e : hdrs.entrySet()) {
                                String k = e.getKey(), v = e.getValue();
                                if (k == null || v == null || k.equalsIgnoreCase("Range") || k.equalsIgnoreCase("User-Agent") || k.equalsIgnoreCase("Host")) continue;
                                c.setRequestProperty(k, v);
                            }
                        }
                        c.setRequestProperty("Range", "bytes=" + sByte + "-" + eByte);
                        code = c.getResponseCode();
                        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                            String loc = c.getHeaderField("Location"); c.disconnect(); c = null;
                            if (loc == null || loc.isEmpty()) return;
                            target = new URL(new URL(target), loc).toString(); continue;
                        }
                        break;
                    }
                    if (c == null || code != 206) return;
                    long tot = tLen;
                    String cr = c.getHeaderField("Content-Range");
                    if (cr != null && cr.contains("/")) {
                        try { long p = Long.parseLong(cr.substring(cr.lastIndexOf('/') + 1).trim()); if (p > 0L) tot = p; } catch (Throwable ignored) {}
                    }
                    if (!isCacheableLength(tot)) return;
                    long expLen = Math.min(BLOCK_SIZE, tot - sByte);
                    if (expLen <= 0L) return;
                    ByteArrayOutputStream baos = new ByteArrayOutputStream((int) expLen);
                    try (InputStream is = c.getInputStream()) {
                        byte[] buf = new byte[32768]; int n;
                        while ((n = is.read(buf)) > 0 && baos.size() < expLen) baos.write(buf, 0, (int) Math.min(n, expLen - baos.size()));
                    }
                    if (baos.size() == (int) expLen) writeBlockAtomic(appCtx, key, blockIdx, baos.toByteArray(), baos.size(), tot);
                } catch (Throwable ignored) {
                } finally {
                    if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
                    IN_FLIGHT.remove(fk);
                }
            });
        } catch (Throwable ignored) { IN_FLIGHT.remove(fk); }
    }

    private static void schedulePruneIfNeeded(final Context ctx) {
        long now = System.currentTimeMillis();
        if (now - sLastPruneMs < 30000L) return;
        sLastPruneMs = now;
        final Context appCtx = ctx.getApplicationContext();
        try { PREFETCH_POOL.execute(() -> pruneToBudget(appCtx)); } catch (Throwable ignored) {}
    }

    private static void pruneToBudget(Context ctx) {
        try {
            File dir = cacheDir(ctx); if (dir == null || !dir.isDirectory()) return;
            File[] files = dir.listFiles(); if (files == null || files.length == 0) return;
            long total = 0L, staleCut = System.currentTimeMillis() - 120000L;
            List<File> blks = new ArrayList<>();
            for (File f : files) {
                if (f == null || !f.isFile()) continue;
                String nm = f.getName();
                if (nm.endsWith(".tmp")) { if (f.lastModified() < staleCut) f.delete(); continue; }
                total += f.length();
                if (nm.endsWith(".blk")) blks.add(f);
            }
            if (total <= MAX_CACHE_BYTES) return;
            Collections.sort(blks, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            long target = (long) (MAX_CACHE_BYTES * 0.80);
            for (File f : blks) { if (total <= target) break; long sz = f.length(); if (f.delete()) total -= sz; }
        } catch (Throwable ignored) {}
    }
}
