package com.rainalert.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

public class RetryJob extends JobService {
    @Override public boolean onStartJob(JobParameters params) {
        new Thread(() -> jobFinished(params, !Alerts.check(getApplicationContext(), 15000, 15000))).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }
}
