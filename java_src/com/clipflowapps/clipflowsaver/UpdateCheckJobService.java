package com.clipflowapps.clipflowsaver;

import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.Context;

public class UpdateCheckJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        try {
            JobScheduler js = (JobScheduler) getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) js.cancel(AutoUpdateManager.JOB_ID_CHECK);
        } catch (Throwable ignored) {}
        try { jobFinished(params, false); } catch (Throwable ignored) {}
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
