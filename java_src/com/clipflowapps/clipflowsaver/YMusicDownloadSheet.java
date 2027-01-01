package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class YMusicDownloadSheet {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicInteger NOTIF_SEQ = new AtomicInteger(5200);
    private static final String PREF_NAME = "mytube_ym_dl_v114";
    private static final int ORANGE = 0xFFD97226;
    private static final int ORANGE_BTN = 0xFFC5611B;
    private static final int BG_SHEET = 0xFF1A1A1A;
    private static final int BG_CARD = 0xFF222222;
    private static final int BG_SEL = 0xFF2A211B;
    private static final int BORDER_DIM = 0xFF3E3E3E;
    private static final int TXT_PRI = 0xFFF3F3F3;
    private static final int TXT_SEC = 0xFF9E9E9E;

    private static int dp(Context c, int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    private static GradientDrawable rounded(int fill, int radDp, int strokeCol, int strokeDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radDp));
        if (strokeDp > 0) g.setStroke(dp(c, strokeDp), strokeCol);
        return g;
    }

    private static String fmtBytes(long b) {
        if (b <= 0) return "";
        double mb = b / (1024.0 * 1024.0);
        if (mb >= 1.0) return String.format(java.util.Locale.US, "%.1f MB", mb);
        return String.format(java.util.Locale.US, "%d KB", Math.max(1, b / 1024));
    }

    private static String httpGet(String urlStr, int readTimeoutMs) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            if (urlStr != null && urlStr.startsWith("http://127.0.0.1:")) ProAudioPlayer.attachBridgeToken(c);
            c.setRequestMethod("GET");
            c.setConnectTimeout(5000);
            c.setReadTimeout(readTimeoutMs);
            InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
            if (in == null) return "";
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String ln;
            while ((ln = br.readLine()) != null) sb.append(ln);
            br.close();
            return sb.toString();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static class RadioDotView extends View {
        boolean checked = false;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RadioDotView(Context c) { super(c); }
        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - dp(getContext(), 2);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(getContext(), 2));
            p.setColor(checked ? ORANGE : 0xFF888888);
            canvas.drawCircle(cx, cy, r, p);
            if (checked) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(ORANGE);
                canvas.drawCircle(cx, cy, r * 0.55f, p);
            }
        }
    }

    private static class VideoItem {
        String key;
        String label;
        String sub;
        long size;
    }

    public static void show(final Activity act, final String vid, final String initTitle, final String artist, final Bitmap thumb, final int bridgePort) {
        if (act == null || act.isFinishing() || vid == null || vid.length() != 11) return;
        if (bridgePort <= 0) {
            Toast.makeText(act, "Download bridge ready nahi hai — thoda rukein", Toast.LENGTH_SHORT).show();
            return;
        }

        final SharedPreferences sp = act.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        final String[] curTitle = {(initTitle != null && !initTitle.isEmpty()) ? initTitle : vid};
        final boolean[] isVideoTab = {false};
        final String[] audioFmt = {sp.getString("last_audio_fmt", "m4a")};
        final String[] audioBitrate = {sp.getString("last_mp3_br", "320")};
        final String[] videoQual = {sp.getString("last_vid_q", "720")};
        final String[] saveFolder = {sp.getString("last_folder", "music")};
        final long[] opusSize = {0L};
        final long[] m4aSize = {0L};
        final long[] mp3Size = {0L};
        final List<VideoItem> videoItems = new ArrayList<>();
        String[] defQuals = {"2160", "1440", "1080", "720", "480", "360"};
        for (String q : defQuals) {
            VideoItem vi = new VideoItem();
            vi.key = q;
            vi.label = q + "p MP4";
            vi.sub = "H.264 + AAC · Original quality";
            vi.size = 0L;
            videoItems.add(vi);
        }

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setGravity(Gravity.BOTTOM);
            dlg.getWindow().setDimAmount(0.55f);
        }

        LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(BG_SHEET);
        float rTop = dp(act, 22);
        sheetBg.setCornerRadii(new float[]{rTop, rTop, rTop, rTop, 0, 0, 0, 0});
        sheet.setBackground(sheetBg);
        ThemeSyncManager.applyBottomNavInsets(sheet, dp(act, 18), dp(act, 10), dp(act, 18), dp(act, 18));

        // Handle pill
        View handle = new View(act);
        handle.setBackground(rounded(0xFF666666, 3, 0, 0, act));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(act, 38), dp(act, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(act, 14);
        sheet.addView(handle, hlp);

        // Header row: thumb + duration badge + title + edit icon
        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout thumbBox = new FrameLayout(act);
        ImageView ivThumb = new ImageView(act);
        ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (thumb != null) ivThumb.setImageBitmap(thumb);
        else ivThumb.setBackgroundColor(0xFF2C2C2C);
        thumbBox.addView(ivThumb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView tvDurBadge = new TextView(act);
        tvDurBadge.setText("");
        tvDurBadge.setTextColor(Color.WHITE);
        tvDurBadge.setTextSize(10f);
        tvDurBadge.setPadding(dp(act, 5), dp(act, 1), dp(act, 5), dp(act, 1));
        tvDurBadge.setBackground(rounded(0xBB000000, 4, 0, 0, act));
        tvDurBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams dblp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        dblp.setMargins(0, 0, dp(act, 4), dp(act, 4));
        thumbBox.addView(tvDurBadge, dblp);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(dp(act, 68), dp(act, 68));
        tblp.rightMargin = dp(act, 12);
        hdr.addView(thumbBox, tblp);

        final TextView tvFileTitle = new TextView(act);
        tvFileTitle.setTextColor(TXT_PRI);
        tvFileTitle.setTextSize(15f);
        tvFileTitle.setTypeface(null, Typeface.BOLD);
        tvFileTitle.setMaxLines(3);
        tvFileTitle.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(tvFileTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnEdit = new TextView(act);
        btnEdit.setText("\u270E");
        btnEdit.setTextColor(TXT_SEC);
        btnEdit.setTextSize(19f);
        btnEdit.setGravity(Gravity.CENTER);
        hdr.addView(btnEdit, new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36)));

        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = dp(act, 14);
        sheet.addView(hdr, hdrLp);

        // Segmented toggle: Audio only | Video
        LinearLayout segWrap = new LinearLayout(act);
        segWrap.setOrientation(LinearLayout.HORIZONTAL);
        segWrap.setBackground(rounded(0xFF262626, 12, 0, 0, act));
        segWrap.setPadding(dp(act, 3), dp(act, 3), dp(act, 3), dp(act, 3));

        final TextView tabAudio = new TextView(act);
        tabAudio.setText("\uD83C\uDFA7  Audio only");
        tabAudio.setTextSize(14f);
        tabAudio.setGravity(Gravity.CENTER);
        tabAudio.setPadding(0, dp(act, 10), 0, dp(act, 10));

        final TextView tabVideo = new TextView(act);
        tabVideo.setText("\uD83C\uDFA5  Video");
        tabVideo.setTextSize(14f);
        tabVideo.setGravity(Gravity.CENTER);
        tabVideo.setPadding(0, dp(act, 10), 0, dp(act, 10));

        segWrap.addView(tabAudio, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        segWrap.addView(tabVideo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.bottomMargin = dp(act, 14);
        sheet.addView(segWrap, segLp);

        // FORMAT label
        final TextView tvFmtLabel = new TextView(act);
        tvFmtLabel.setText("FORMAT");
        tvFmtLabel.setTextColor(TXT_SEC);
        tvFmtLabel.setTextSize(12f);
        tvFmtLabel.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams flLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flLp.bottomMargin = dp(act, 8);
        sheet.addView(tvFmtLabel, flLp);

        // Dynamic format cards container inside compact ScrollView
        ScrollView fmtScroll = new ScrollView(act);
        fmtScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final LinearLayout fmtContainer = new LinearLayout(act);
        fmtContainer.setOrientation(LinearLayout.VERTICAL);
        fmtScroll.addView(fmtContainer, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 210));
        scLp.bottomMargin = dp(act, 12);
        sheet.addView(fmtScroll, scLp);

        // Metadata / Settings Rows (Quality, Audio track, Save to)
        final TextView tvQualVal = new TextView(act);
        final TextView tvSaveVal = new TextView(act);
        LinearLayout metaRows = new LinearLayout(act);
        metaRows.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout rowQual = makeSettingRow(act, "HD", "Quality", tvQualVal);
        final LinearLayout rowTrack = makeSettingRow(act, "\u266B", "Audio track", null);
        final LinearLayout rowSave = makeSettingRow(act, "\uD83D\uDCC1", "Save to", tvSaveVal);
        metaRows.addView(rowQual);
        metaRows.addView(rowTrack);
        metaRows.addView(rowSave);
        sheet.addView(metaRows);

        // Quick download checkbox
        final CheckBox cbQuick = new CheckBox(act);
        cbQuick.setText("  Save as Quick download");
        cbQuick.setTextColor(TXT_PRI);
        cbQuick.setTextSize(14f);
        cbQuick.setChecked(sp.getBoolean("quick_dl", false));
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cblp.topMargin = dp(act, 6);
        cblp.bottomMargin = dp(act, 14);
        sheet.addView(cbQuick, cblp);

        // Big orange CTA Download button
        final TextView btnDownload = new TextView(act);
        btnDownload.setTextColor(Color.WHITE);
        btnDownload.setTextSize(16.2f);
        btnDownload.setTypeface(null, Typeface.BOLD);
        btnDownload.setGravity(Gravity.CENTER);
        btnDownload.setBackground(rounded(ORANGE_BTN, 12, 0, 0, act));
        btnDownload.setPadding(0, dp(act, 13), 0, dp(act, 13));
        sheet.addView(btnDownload, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable[] refreshUi = new Runnable[1];
        refreshUi[0] = () -> {
            String ext = isVideoTab[0] ? ".mp4" : ("." + audioFmt[0]);
            /* DS_STRIP_EXT_FIX */
            String cleanBase = (curTitle[0] != null ? curTitle[0] : vid).replaceAll("(?i)(\\.(mp4|mkv|webm|mp3|m4a|opus|aac|wav|flac|ogg))+$", "").trim();
            if (cleanBase.isEmpty()) cleanBase = vid;
            tvFileTitle.setText(cleanBase + ext);

            if (!isVideoTab[0]) {
                tabAudio.setBackground(rounded(0xFF171717, 10, 0, 0, act));
                tabAudio.setTextColor(TXT_PRI);
                tabAudio.setTypeface(null, Typeface.BOLD);
                tabVideo.setBackground(null);
                tabVideo.setTextColor(TXT_SEC);
                tabVideo.setTypeface(null, Typeface.NORMAL);
                tvFmtLabel.setText("FORMAT");
            } else {
                tabVideo.setBackground(rounded(0xFF171717, 10, 0, 0, act));
                tabVideo.setTextColor(TXT_PRI);
                tabVideo.setTypeface(null, Typeface.BOLD);
                tabAudio.setBackground(null);
                tabAudio.setTextColor(TXT_SEC);
                tabAudio.setTypeface(null, Typeface.NORMAL);
                tvFmtLabel.setText("VIDEO QUALITY (MP4)");
            }

            fmtContainer.removeAllViews();
            long activeSize = 0L;

            if (!isVideoTab[0]) {
                String[][] audioOpts = {
                    {"opus", "Opus", "Opus · original stream (instant)", fmtBytes(opusSize[0])},
                    {"m4a", "M4A", "AAC · original stream (instant)", fmtBytes(m4aSize[0])},
                    {"mp3", "MP3", "Plays everywhere (" + audioBitrate[0] + "k)", fmtBytes(mp3Size[0])}
                };
                for (String[] opt : audioOpts) {
                    boolean sel = opt[0].equals(audioFmt[0]);
                    if (sel) {
                        activeSize = "opus".equals(opt[0]) ? opusSize[0] : ("m4a".equals(opt[0]) ? m4aSize[0] : mp3Size[0]);
                    }
                    String sub = opt[2] + (opt[3].isEmpty() ? "" : (" · " + opt[3]));
                    fmtContainer.addView(makeRadioCard(act, opt[1], sub, sel, () -> {
                        audioFmt[0] = opt[0];
                        refreshUi[0].run();
                    }));
                }
                String szTxt = fmtBytes(activeSize);
                String qLabel = "mp3".equals(audioFmt[0]) ? (audioBitrate[0] + " kbps") : "Best";
                tvQualVal.setText(qLabel + (szTxt.isEmpty() ? "" : (" · " + szTxt)) + "  >");
                tvSaveVal.setText(("music".equals(saveFolder[0]) ? "Music" : "Downloads/MP3") + "  >");
                String fmtUp = audioFmt[0].toUpperCase();
                btnDownload.setText("Download " + fmtUp + (szTxt.isEmpty() ? "" : (" · " + szTxt)));
            } else {
                for (VideoItem vi : videoItems) {
                    boolean sel = vi.key.equals(videoQual[0]);
                    if (sel) activeSize = vi.size;
                    String sz = fmtBytes(vi.size);
                    String sub = vi.sub + (sz.isEmpty() ? "" : (" · " + sz));
                    fmtContainer.addView(makeRadioCard(act, vi.label, sub, sel, () -> {
                        videoQual[0] = vi.key;
                        refreshUi[0].run();
                    }));
                }
                String szTxt = fmtBytes(activeSize);
                String qDisp = "4320".equals(videoQual[0]) ? "8K 4320p" : ("2160".equals(videoQual[0]) ? "4K 2160p" : ("1440".equals(videoQual[0]) ? "2K 1440p" : (videoQual[0] + "p")));
                tvQualVal.setText(qDisp + (szTxt.isEmpty() ? "" : (" · " + szTxt)) + "  >");
                tvSaveVal.setText("Video  >");
                btnDownload.setText("Download MP4 (" + qDisp + ")" + (szTxt.isEmpty() ? "" : (" · " + szTxt)));
            }
        };

        tabAudio.setOnClickListener(v -> { isVideoTab[0] = false; refreshUi[0].run(); });
        tabVideo.setOnClickListener(v -> { isVideoTab[0] = true; refreshUi[0].run(); });

        btnEdit.setOnClickListener(v -> {
            ModernDialogSheet.showInput(
                act, "Rename file", "Download hone wali file ka naam badlein",
                curTitle[0], "Naya naam likhein", "Save",
                raw -> {
                    String nv = raw.trim();
                    if (!nv.isEmpty()) {
                        curTitle[0] = nv;
                        refreshUi[0].run();
                    }
                }
            );
        });

        rowQual.setOnClickListener(v -> {
            if (!isVideoTab[0] && "mp3".equals(audioFmt[0])) {
                final String[] brs = {"320", "192", "128"};
                ActionBottomSheet.show(
                    act, "MP3 Quality", "Audio bitrate chuno",
                    new String[]{"320 kbps (High)", "192 kbps (Fast)", "128 kbps (Compact)"},
                    new String[]{"320", "192", "128"},
                    new int[]{0xFF10B981, 0xFF2563EB, 0xFF7C3AED},
                    w -> {
                        audioBitrate[0] = brs[w];
                        refreshUi[0].run();
                    }
                );
            } else if (isVideoTab[0]) {
                Toast.makeText(act, "Upar list se Video Quality select karein", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(act, "Original best quality stream selected hai", Toast.LENGTH_SHORT).show();
            }
        });

        rowSave.setOnClickListener(v -> {
            if (!isVideoTab[0]) {
                saveFolder[0] = "music".equals(saveFolder[0]) ? "mp3" : "music";
                refreshUi[0].run();
            }
        });

        btnDownload.setOnClickListener(v -> {
            sp.edit()
                .putString("last_audio_fmt", audioFmt[0])
                .putString("last_mp3_br", audioBitrate[0])
                .putString("last_vid_q", videoQual[0])
                .putString("last_folder", saveFolder[0])
                .putBoolean("quick_dl", cbQuick.isChecked())
                .apply();

            final String mode = isVideoTab[0] ? "video" : "audio";
            final String fmt = isVideoTab[0] ? "mp4" : audioFmt[0];
            final String q = isVideoTab[0] ? videoQual[0] : audioBitrate[0];
            final String folder = isVideoTab[0] ? "video" : saveFolder[0];
            String _cleanFn = (curTitle[0] != null ? curTitle[0] : vid).replaceAll("(?i)(\\.(mp4|mkv|webm|mp3|m4a|opus|aac|wav|flac|ogg))+$", "").trim();
            final String fName = _cleanFn.isEmpty() ? vid : _cleanFn;
            dlg.dismiss();
            startBridgeDownload(act.getApplicationContext(), bridgePort, vid, mode, fmt, q, folder, fName);
        });

        refreshUi[0].run();
        dlg.setContentView(sheet);
        if (dlg.getWindow() != null) {
            final Window dw = dlg.getWindow();
            dw.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            /* DS_DARK_NAV_A16 */
            try {
                if (Build.VERSION.SDK_INT >= 21) {
                    dw.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                    dw.setNavigationBarColor(BG_SHEET);
                }
                if (Build.VERSION.SDK_INT >= 30 && dw.getInsetsController() != null) {
                    dw.getInsetsController().setSystemBarsAppearance(0, android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                }
            } catch (Throwable ignored) {}
        }
        dlg.show();

        // Fetch exact stream sizes & video qualities in background
        new Thread(() -> {
            try {
                String resp = httpGet("http://127.0.0.1:" + bridgePort + "/formats?id=" + vid, 18000);
                if (resp == null || resp.isEmpty()) return;
                JSONObject root = new JSONObject(resp);
                if (!root.optBoolean("ok", false)) return;
                final String durStr = root.optString("duration", "");
                JSONObject audObj = root.optJSONObject("audio");
                if (audObj != null) {
                    opusSize[0] = audObj.optLong("opus_size", 0L);
                    m4aSize[0] = audObj.optLong("m4a_size", 0L);
                    mp3Size[0] = audObj.optLong("mp3_size", 0L);
                }
                JSONArray vids = root.optJSONArray("videos");
                final List<VideoItem> parsedV = new ArrayList<>();
                if (vids != null && vids.length() > 0) {
                    for (int i = 0; i < vids.length(); i++) {
                        JSONObject vo = vids.optJSONObject(i);
                        if (vo == null) continue;
                        VideoItem vi = new VideoItem();
                        vi.key = vo.optString("key", "720");
                        vi.label = vo.optString("label", vi.key + "p") + " MP4";
                        String vcTag = vo.optString("vcodec", "H.264");
                        vi.sub = vo.optBoolean("progressive", false) ? "MP4 · Direct stream (instant)" : (vcTag + " + AAC · Fast remux");
                        vi.size = vo.optLong("size", 0L);
                        parsedV.add(vi);
                    }
                }
                MAIN.post(() -> {
                    if (act.isFinishing() || (Build.VERSION.SDK_INT >= 17 && act.isDestroyed()) || !dlg.isShowing()) return;
                    if (!durStr.isEmpty()) {
                        tvDurBadge.setText(durStr);
                        tvDurBadge.setVisibility(View.VISIBLE);
                    }
                    if (!parsedV.isEmpty()) {
                        videoItems.clear();
                        videoItems.addAll(parsedV);
                        boolean found = false;
                        for (VideoItem vi : videoItems) {
                            if (vi.key.equals(videoQual[0])) { found = true; break; }
                        }
                        if (!found) videoQual[0] = videoItems.get(0).key;
                    }
                    refreshUi[0].run();
                });
            } catch (Throwable ignored) {}
        }, "ym-fmt-fetch").start();
    }

    private static LinearLayout makeRadioCard(Context c, String title, String sub, boolean selected, Runnable onClick) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(rounded(selected ? BG_SEL : BG_CARD, 12, selected ? ORANGE : BORDER_DIM, selected ? 2 : 1, c));
        card.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(c, 8);
        card.setLayoutParams(clp);

        RadioDotView dot = new RadioDotView(c);
        dot.checked = selected;
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(c, 22), dp(c, 22));
        dlp.rightMargin = dp(c, 14);
        card.addView(dot, dlp);

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(c);
        t1.setText(title);
        t1.setTextColor(TXT_PRI);
        t1.setTextSize(15f);
        t1.setTypeface(null, Typeface.BOLD);
        TextView t2 = new TextView(c);
        t2.setText(sub);
        t2.setTextColor(TXT_SEC);
        t2.setTextSize(12.5f);
        texts.addView(t1);
        texts.addView(t2);
        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        card.setOnClickListener(v -> onClick.run());
        return card;
    }

    private static LinearLayout makeSettingRow(Context c, String iconTxt, String label, TextView valTv) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(c, 2), dp(c, 9), dp(c, 2), dp(c, 9));

        TextView ic = new TextView(c);
        ic.setText(iconTxt);
        ic.setTextColor(TXT_SEC);
        ic.setTextSize(13f);
        ic.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 28), ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.rightMargin = dp(c, 10);
        r.addView(ic, ilp);

        TextView lb = new TextView(c);
        lb.setText(label);
        lb.setTextColor(TXT_PRI);
        lb.setTextSize(14.5f);
        r.addView(lb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView rv = (valTv != null) ? valTv : new TextView(c);
        if (valTv == null) rv.setText("Default  >");
        rv.setTextColor(TXT_SEC);
        rv.setTextSize(14f);
        r.addView(rv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private static class BridgeJobState {
        String jobKey = "";
        int port = 0;
        int nid = 0;
        String title = "";
        String fmt = "";
        String stage = "Starting...";
        String speed = "";
        int pct = 0;
        boolean paused = false;
        boolean cancelled = false;
        String chId = "mytube_ym_dl";
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, BridgeJobState> sBridgeJobs =
        new java.util.concurrent.ConcurrentHashMap<String, BridgeJobState>();

    public static int getActiveCount() {
        return sBridgeJobs.size();
    }

    public static String getActiveJobsJson() {
        try {
            JSONArray arr = new JSONArray();
            for (BridgeJobState j : sBridgeJobs.values()) {
                if (j == null || j.cancelled) continue;
                JSONObject o = new JSONObject();
                o.put("source", "ym");
                o.put("id", j.jobKey);
                o.put("port", j.port);
                o.put("nid", j.nid);
                o.put("title", j.title != null ? j.title : "YouTube Download");
                o.put("pct", j.pct);
                o.put("paused", j.paused);
                String st = j.paused ? ("Paused · " + j.pct + "%") : (j.stage + (j.pct > 0 ? (" (" + j.pct + "%)") : ""));
                if (!j.paused && j.speed != null && !j.speed.isEmpty()) {
                    st = st + " · " + j.speed;
                }
                o.put("status", st);
                arr.put(o);
            }
            return arr.toString();
        } catch (Throwable ignored) {
            return "[]";
        }
    }

    private static android.app.PendingIntent buildDownloadingTabPi(Context ctx, int reqCode) {
        int piFlags = android.app.PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? android.app.PendingIntent.FLAG_IMMUTABLE : 0);
        android.content.Intent it = new android.content.Intent();
        it.setClassName(ctx.getPackageName(), "com.clipflowapps.clipflowsaver.DownloadsLibraryActivity");
        it.setAction(DownloadKeepAliveService.ACTION_OPEN_DOWNLOADING_TAB);
        it.setData(android.net.Uri.parse("mytube://downloading/ym_" + reqCode));
        it.putExtra("open_tab", "downloading");
        it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return android.app.PendingIntent.getActivity(ctx, reqCode, it, piFlags);
    }

    public static void togglePauseBridgeJob(final Context ctx, final int port, final String jobKey, final int nid) {
        if (ctx == null || jobKey == null || jobKey.isEmpty()) return;
        final BridgeJobState st = sBridgeJobs.get(jobKey);
        if (st != null) {
            st.paused = !st.paused;
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            postActiveNotif(ctx, nm, st);
        }
        new Thread(() -> {
            try {
                if (port > 0) {
                    String res = httpGet("http://127.0.0.1:" + port + "/dl_pause?job=" + URLEncoder.encode(jobKey, "UTF-8"), 6000);
                    if (res != null && !res.isEmpty() && st != null) {
                        JSONObject o = new JSONObject(res);
                        st.paused = o.optBoolean("paused", st.paused);
                        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                        postActiveNotif(ctx, nm, st);
                    }
                }
            } catch (Throwable ignored) {}
        }, "ym-dl-pause").start();
    }

    public static void cancelBridgeJob(final Context ctx, final int port, final String jobKey, final int nid) {
        if (ctx == null) return;
        if (jobKey != null && !jobKey.isEmpty()) {
            BridgeJobState st = sBridgeJobs.remove(jobKey);
            if (st != null) st.cancelled = true;
        }
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nid > 0) nm.cancel(nid);
        } catch (Throwable ignored) {}
        new Thread(() -> {
            try {
                if (port > 0 && jobKey != null && !jobKey.isEmpty()) {
                    httpGet("http://127.0.0.1:" + port + "/dl_cancel?job=" + URLEncoder.encode(jobKey, "UTF-8"), 6000);
                }
            } catch (Throwable ignored) {}
        }, "ym-dl-cancel").start();
    }

    private static void postActiveNotif(Context ctx, NotificationManager nm, BridgeJobState st) {
        if (ctx == null || nm == null || st == null || st.cancelled) return;
        try {
            Notification.Builder b = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, st.chId)
                : new Notification.Builder(ctx);
            b.setSmallIcon(android.R.drawable.stat_sys_download);
            String ttl = st.paused
                ? ("Paused (" + Math.max(0, st.pct) + "%)")
                : (st.stage + (st.pct > 0 ? (" (" + st.pct + "%)") : ""));
            String sub = st.title;
            if (!st.paused && st.speed != null && !st.speed.isEmpty()) {
                sub = st.speed + " · " + st.title;
            } else if (st.paused) {
                sub = "Tap Resume to continue · " + st.title;
            }
            b.setContentTitle(ttl);
            b.setContentText(sub);
            b.setOnlyAlertOnce(true);
            b.setOngoing(true);
            b.setProgress(100, Math.max(0, Math.min(100, st.pct)), !st.paused && st.pct <= 0);
            b.setContentIntent(buildDownloadingTabPi(ctx, st.nid));

            int piFlags = android.app.PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? android.app.PendingIntent.FLAG_IMMUTABLE : 0);
            android.content.Intent pauseIt = new android.content.Intent(ctx, DownloadKeepAliveService.class);
            pauseIt.setAction(DownloadKeepAliveService.ACTION_YM_PAUSE_RESUME);
            pauseIt.setData(android.net.Uri.parse("mytube://ym-pause/" + st.jobKey));
            pauseIt.putExtra("job_key", st.jobKey);
            pauseIt.putExtra("port", st.port);
            pauseIt.putExtra("nid", st.nid);
            android.app.PendingIntent pausePi = android.app.PendingIntent.getService(ctx, st.nid + 10000, pauseIt, piFlags);

            android.content.Intent cancelIt = new android.content.Intent(ctx, DownloadKeepAliveService.class);
            cancelIt.setAction(DownloadKeepAliveService.ACTION_YM_CANCEL);
            cancelIt.setData(android.net.Uri.parse("mytube://ym-cancel/" + st.jobKey));
            cancelIt.putExtra("job_key", st.jobKey);
            cancelIt.putExtra("port", st.port);
            cancelIt.putExtra("nid", st.nid);
            android.app.PendingIntent cancelPi = android.app.PendingIntent.getService(ctx, st.nid + 20000, cancelIt, piFlags);

            b.addAction(0, st.paused ? "Resume" : "Pause", pausePi);
            b.addAction(0, "Cancel", cancelPi);
            nm.notify(st.nid, b.build());
        } catch (Throwable ignored) {}
    }

    private static void startBridgeDownload(final Context ctx, final int port, final String vid, final String mode, final String fmt, final String q, final String folder, final String name) {
        final int nid = NOTIF_SEQ.incrementAndGet();
        final String chId = "mytube_ym_dl";
        final NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(chId, "MyTube Downloads", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        final String safeTitle = (name != null && !name.trim().isEmpty()) ? name.trim() : vid;
        MAIN.post(() -> Toast.makeText(ctx, "Downloading " + fmt.toUpperCase() + "...", Toast.LENGTH_SHORT).show());

        new Thread(() -> {
            String jobKey = "";
            BridgeJobState local = null;
            boolean locksAcquired = false;
            try {
                String encName = URLEncoder.encode(safeTitle, "UTF-8");
                String startUrl = "http://127.0.0.1:" + port + "/dl_start?id=" + vid
                    + "&mode=" + mode + "&fmt=" + fmt + "&q=" + q + "&folder=" + folder + "&name=" + encName;
                JSONObject st = new JSONObject(httpGet(startUrl, 12000));
                if (!st.optBoolean("ok", false)) {
                    postNotif(ctx, nm, chId, nid, "Download failed", st.optString("err", "error"), 0, false, true);
                    return;
                }
                jobKey = st.optString("job", "");
                local = new BridgeJobState();
                local.jobKey = jobKey;
                local.port = port;
                local.nid = nid;
                local.title = safeTitle;
                local.fmt = fmt;
                local.stage = "Downloading " + fmt.toUpperCase() + "...";
                local.pct = 1;
                local.chId = chId;
                if (!jobKey.isEmpty()) sBridgeJobs.put(jobKey, local);
                DownloadKeepAliveService.acquireTransferLocks(ctx);
                locksAcquired = true;
                postActiveNotif(ctx, nm, local);

                int pollErrs = 0;
                int activeTicks = 0;
                while (activeTicks < 3600) {
                    Thread.sleep(650);
                    if (local.cancelled) return;
                    String js;
                    try {
                        js = httpGet("http://127.0.0.1:" + port + "/dl_status?job=" + URLEncoder.encode(jobKey, "UTF-8"), 8000);
                        pollErrs = 0;
                    } catch (Throwable pe) {
                        if (++pollErrs >= 8) throw pe;
                        continue;
                    }
                    if (local.cancelled) return;
                    if (js == null || js.isEmpty()) continue;
                    JSONObject j = new JSONObject(js);
                    int pct = j.optInt("pct", 0);
                    String stage = j.optString("stage", "Downloading...");
                    String speed = j.optString("speed", "");
                    boolean paused = j.optBoolean("paused", false);
                    boolean cancelled = j.optBoolean("cancelled", false);
                    boolean done = j.optBoolean("done", false);
                    String err = j.optString("err", "");
                    String file = j.optString("file", "");

                    if (cancelled || "Cancelled".equalsIgnoreCase(err)) {
                        sBridgeJobs.remove(jobKey);
                        if (nm != null) nm.cancel(nid);
                        return;
                    }

                    if (done) {
                        sBridgeJobs.remove(jobKey);
                        if (!err.isEmpty() || file.isEmpty()) {
                            postNotif(ctx, nm, chId, nid, "Download failed", err.isEmpty() ? "Unknown error" : err, 0, false, true);
                            MAIN.post(() -> Toast.makeText(ctx, "Download fail: " + err, Toast.LENGTH_LONG).show());
                        } else {
                            try { MediaDeleteHelper.bumpChangeVersion(); } catch (Throwable ignored) {}
                            final String fTitle = "Saved " + fmt.toUpperCase();
                            final String fName = safeTitle;
                            final String fFile = file;
                            postNotif(ctx, nm, chId, nid, fTitle, fName, 100, false, false);
                            try {
                                MediaScannerConnection.scanFile(ctx, new String[]{fFile}, null, (scanPath, scanUri) -> {
                                    try {
                                        if (scanUri == null) return;
                                        String low = fFile.toLowerCase(java.util.Locale.US);
                                        String mime = (low.endsWith(".mp4") || low.endsWith(".mkv") || low.endsWith(".webm")) ? "video/*" : "audio/*";
                                        android.content.Intent view = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                                        view.setDataAndType(scanUri, mime);
                                        view.setClipData(android.content.ClipData.newRawUri("media", scanUri));
                                        view.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                                        android.content.Intent chooser = android.content.Intent.createChooser(view, "Open with");
                                        chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                        int piFlags = android.app.PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? android.app.PendingIntent.FLAG_IMMUTABLE : 0);
                                        android.app.PendingIntent pi = android.app.PendingIntent.getActivity(ctx, nid + 30000, chooser, piFlags);
                                        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                                            ? new Notification.Builder(ctx, chId)
                                            : new Notification.Builder(ctx);
                                        nb.setContentTitle(fTitle)
                                          .setContentText(fName)
                                          .setSmallIcon(ctx.getApplicationInfo().icon)
                                          .setContentIntent(pi)
                                          .setAutoCancel(true)
                                          .setOngoing(false)
                                          .setOnlyAlertOnce(true);
                                        nm.notify(nid, nb.build());
                                    } catch (Throwable ignored) {}
                                });
                            } catch (Throwable ignored) {}
                            MAIN.post(() -> Toast.makeText(ctx, "Saved: " + new java.io.File(file).getName(), Toast.LENGTH_SHORT).show());
                        }
                        return;
                    } else {
                        local.pct = pct;
                        local.stage = stage;
                        local.speed = speed;
                        local.paused = paused;
                        if (!paused) activeTicks++;
                        postActiveNotif(ctx, nm, local);
                    }
                }
                if (!jobKey.isEmpty()) sBridgeJobs.remove(jobKey);
                postNotif(ctx, nm, chId, nid, "Download timeout", safeTitle, 0, false, true);
            } catch (Throwable t) {
                if (!jobKey.isEmpty()) sBridgeJobs.remove(jobKey);
                if (local == null || !local.cancelled) {
                    postNotif(ctx, nm, chId, nid, "Download error", String.valueOf(t.getMessage()), 0, false, true);
                }
            } finally {
                if (!jobKey.isEmpty()) sBridgeJobs.remove(jobKey);
                if (locksAcquired) {
                    try { DownloadKeepAliveService.releaseTransferLocks(false); } catch (Throwable ignored) {}
                }
            }
        }, "ym-dl-poll").start();
    }

    private static void postNotif(Context ctx, NotificationManager nm, String chId, int nid, String title, String text, int pct, boolean indet, boolean isErr) {
        if (nm == null) return;
        try {
            Notification.Builder b = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, chId)
                : new Notification.Builder(ctx);
            b.setSmallIcon(pct >= 100 || isErr ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_sys_download);
            b.setContentTitle(title);
            b.setContentText(text);
            if (pct < 100 && !isErr) {
                b.setOngoing(true);
                b.setOnlyAlertOnce(true);
                b.setProgress(100, Math.max(0, Math.min(100, pct)), indet);
                b.setContentIntent(buildDownloadingTabPi(ctx, nid));
            } else {
                b.setOngoing(false);
                b.setAutoCancel(true);
                if (pct >= 100 && !isErr) {
                    b.setContentIntent(buildDownloadingTabPi(ctx, nid + 30000));
                }
            }
            nm.notify(nid, b.build());
        } catch (Throwable ignored) {}
    }
}
