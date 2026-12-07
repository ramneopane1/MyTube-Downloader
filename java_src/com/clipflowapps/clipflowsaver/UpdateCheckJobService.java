package com.clipflowapps.clipflowsaver;

import android.app.job.JobParameters;
import android.app.job.JobService;

public class UpdateCheckJobService extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(() -> {
            try {
                AutoUpdateManager.checkForUpdateSync(getApplicationContext(), false, null);
            } catch (Throwable ignored) {
            } finally {
                try { jobFinished(params, false); } catch (Throwable ignored) {}
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
