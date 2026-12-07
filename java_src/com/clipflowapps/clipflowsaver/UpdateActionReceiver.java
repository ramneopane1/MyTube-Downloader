package com.clipflowapps.clipflowsaver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class UpdateActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (AutoUpdateManager.ACTION_DO_UPDATE.equals(action)) {
            String tag = intent.getStringExtra("tag");
            String apkUrl = intent.getStringExtra("apk_url");
            AutoUpdateManager.startUpdateDownload(context.getApplicationContext(), tag, apkUrl);
        } else if (AutoUpdateManager.ACTION_INSTALL_READY.equals(action)) {
            AutoUpdateManager.launchApkInstaller(context.getApplicationContext());
        }
    }
}
