package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ShareProxyActivity extends Activity {
    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s<>\"']+");

    private String extractUrl(Intent intent) {
        if (intent == null) return null;
        String[] candidates = new String[4];
        int idx = 0;
        try { String s = intent.getStringExtra(Intent.EXTRA_TEXT); if (s != null) candidates[idx++] = s; } catch (Exception ignored) {}
        try { CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_TEXT); if (cs != null) candidates[idx++] = cs.toString(); } catch (Exception ignored) {}
        try {
            ClipData clip = intent.getClipData();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence t = clip.getItemAt(0).coerceToText(this);
                if (t != null) candidates[idx++] = t.toString();
            }
        } catch (Exception ignored) {}
        try { String ds = intent.getDataString(); if (ds != null) candidates[idx++] = ds; } catch (Exception ignored) {}

        for (int i = 0; i < idx; i++) {
            if (candidates[i] == null) continue;
            Matcher m = URL_PATTERN.matcher(candidates[i]);
            if (m.find()) return m.group(0);
        }
        return null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
        String url = extractUrl(getIntent());
        if (url != null) {
            // [v27.0] Removed proxy startForegroundService to prevent Android 14/15 crash

            long _shareTs = System.currentTimeMillis();
            String _shareNonce = _shareTs + "_" + java.util.UUID.randomUUID().toString().substring(0, 8);
            boolean handled = ShareBridge.dispatch(url, _shareNonce, _shareTs);
            if (!handled) {
                try {
                    if (EasySetupHelper.isOverlayOk(this)) {
                        android.widget.Toast.makeText(getApplicationContext(), "MyTube: Link mil gaya, qualities load ho rahi hain...", android.widget.Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable ignored) {}
                try {
                    Intent launch = new Intent();
                    launch.setClassName(getPackageName(), "org.kivy.android.PythonActivity");
                    launch.setAction(Intent.ACTION_SEND);
                    launch.setType("text/plain");
                    launch.putExtra(Intent.EXTRA_TEXT, url);
                    launch.putExtra("mytube_share_nonce", _shareNonce);
                    launch.putExtra("mytube_share_ts", _shareTs);
                    launch.putExtra("mytube_silent_cold", true);
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                    startActivity(launch);
                } catch (Exception ignored) {}
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
