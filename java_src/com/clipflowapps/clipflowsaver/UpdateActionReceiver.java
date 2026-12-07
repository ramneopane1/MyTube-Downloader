package com.clipflowapps.clipflowsaver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class UpdateActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (AutoUpdateManager.ACTION_DO_UPDATE.equals(intent.getAction())) {
            String apkUrl = intent.getStringExtra("apk_url");
            AutoUpdateManager.openUpdateInBrowser(context.getApplicationContext(), apkUrl);
        }
    }
}
