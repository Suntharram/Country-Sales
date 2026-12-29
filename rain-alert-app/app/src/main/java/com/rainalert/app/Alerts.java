package com.rainalert.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import java.time.ZonedDateTime;

/** Schedules the daily alarm and posts the notification. */
final class Alerts {
    static final String ACTION = "com.rainalert.app.DAILY";
    static final String CHANNEL = "rain";
    static final int ID = 1;

    static ZonedDateTime next(ZonedDateTime now, int hour, int minute) {
        ZonedDateTime t = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0);
        return t.isAfter(now) ? t : t.plusDays(1);
    }

    static void schedule(Context c) {
        Prefs p = new Prefs(c);
        long at = next(ZonedDateTime.now(), p.hour(), p.minute()).toInstant().toEpochMilli();
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, AlarmReceiver.class).setAction(ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }

    /** Runs off the main thread. The alert goes out first; AI wording is added after, so AI trouble never blocks it. */
    static boolean check(Context c, int weatherTimeoutMs, int aiTimeoutMs) {
        Prefs p = new Prefs(c);
        Forecast f;
        try {
            f = Net.forecast(p.lat(), p.lon(), p.place(), weatherTimeoutMs);
        } catch (Exception e) {
            Log.w("RainAlert", "Forecast failed", e);
            return false;
        }
        show(c, f.title(), f.advice());
        if (!p.key().isEmpty()) {
            try { show(c, f.title(), Net.gemini(p.key(), Net.alertPrompt(f), aiTimeoutMs), true); }
            catch (Exception e) { Log.w("RainAlert", "AI wording skipped: " + e.getMessage()); }
        }
        return true;
    }

    static void retryWhenOnline(Context c) {
        c.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(2, new ComponentName(c, RetryJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(5 * 60_000L, JobInfo.BACKOFF_POLICY_LINEAR).build());
    }

    static void show(Context c, String title, String text) { show(c, title, text, false); }

    private static void show(Context c, String title, String text, boolean silentUpdate) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Daily rain alert",
                NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(ID, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_rain).setColor(0xFF1565C0)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(silentUpdate).build());
    }
}
