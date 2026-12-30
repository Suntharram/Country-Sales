package com.rainalert.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

import java.util.ArrayList;
import java.util.List;

/** The hourly backup, and the retry when an alarm found no internet. */
public class CheckJob extends JobService {
    @Override public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            Alerts.schedule(getApplicationContext());
            List<String> aloud = new ArrayList<>();
            boolean loaded = Alerts.check(getApplicationContext(), false, aloud);
            for (String s : aloud) Alerts.say(getApplicationContext(), s);
            jobFinished(params, !loaded);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }
}
