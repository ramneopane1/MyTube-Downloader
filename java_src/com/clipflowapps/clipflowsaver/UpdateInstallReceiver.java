package com.clipflowapps.clipflowsaver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

public class UpdateInstallReceiver extends BroadcastReceiver {
    public static final String ACTION_INSTALL_STATUS = "com.clipflowapps.clipflowsaver.ACTION_INSTALL_STATUS";

    private static void relaunchApp(Context ctx) {
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                ctx.startActivity(launch);
            }
        } catch (Throwable ignored) {}
    }

    private static void toastMain(final Context ctx, final String msg) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show(); } catch (Throwable ignored) {}
        });
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        Context appCtx = context.getApplicationContext();

        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            relaunchApp(appCtx);
            return;
        }

        if (ACTION_INSTALL_STATUS.equals(action)) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                try {
                    Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        appCtx.startActivity(confirm);
                        return;
                    }
                } catch (Throwable ignored) {}
                AutoUpdateManager.launchApkInstallerView(appCtx);
                AutoUpdateManager.onInstallRetryReady("Update prompt khul gaya hai. Confirm karke install karein.");
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                toastMain(appCtx, "MyTube update ho gaya! Naya version khul raha hai...");
                relaunchApp(appCtx);
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                AutoUpdateManager.onInstallRetryReady("Update cancel ho gaya. App chalane ke liye Install Update dabayein.");
            } else {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                String err = (msg != null && !msg.trim().isEmpty()) ? msg.trim() : ("Error code " + status);
                AutoUpdateManager.onInstallRetryReady("Direct install fail (" + err + "). Dubara try karein.");
                AutoUpdateManager.launchApkInstallerView(appCtx);
            }
        }
    }
}
