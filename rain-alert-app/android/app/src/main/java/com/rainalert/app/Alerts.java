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
import android.media.AudioManager;
import android.os.Build;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Decides when to alert. Three things can start a check, so one failing does not lose the alert: the daily alarm,
 * an hourly background job, and opening the app.
 */
final class Alerts {
    static final String DAILY = "com.rainalert.app.DAILY", RAIN = "com.rainalert.app.RAIN",
            SNOOZE = "com.rainalert.app.SNOOZE", TEST = "com.rainalert.app.TEST";
    static final String LOUD = "rain", SILENT = "rain_quiet", WORK = "work";
    static final int ID_DAILY = 1, ID_WARNING = 2, ID_WORKING = 3;
    private static final int JOB_RETRY = 2, JOB_HOURLY = 3, LATE_HOURS = 4;
    private static final long MINUTE = 60_000L;

    static ZonedDateTime next(ZonedDateTime now, int hour, int minute) {
        ZonedDateTime t = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0);
        return t.isAfter(now) ? t : t.plusDays(1);
    }

    /** True from the alert time until a few hours later, if today's alert has not gone out. */
    static boolean dailyDue(Prefs p, ZonedDateTime now) {
        ZonedDateTime at = now.withHour(p.hour()).withMinute(p.minute()).withSecond(0).withNano(0);
        return !now.isBefore(at) && now.isBefore(at.plusHours(LATE_HOURS))
                && !now.toLocalDate().toString().equals(p.p.getString("last_daily", ""));
    }

    static void markDaily(Prefs p, ZonedDateTime now) {
        p.p.edit().putString("last_daily", now.toLocalDate().toString()).apply();
    }

    static void schedule(Context c) {
        Prefs p = new Prefs(c);
        alarm(c, DAILY, next(ZonedDateTime.now(), p.hour(), p.minute()).toInstant().toEpochMilli(), true);
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(JOB_HOURLY) == null)
            js.schedule(new JobInfo.Builder(JOB_HOURLY, new ComponentName(c, CheckJob.class)).setPersisted(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(60 * MINUTE).build());
    }

    /** Alarm-clock alarms are the kind Android delays least. */
    static void alarm(Context c, String action, long at, boolean clock) {
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, AlarmReceiver.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else if (clock) am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, open(c, false)), pi);
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }

    static void retryWhenOnline(Context c) {
        c.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(JOB_RETRY, new ComponentName(c, CheckJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(5 * MINUTE, JobInfo.BACKOFF_POLICY_LINEAR).build());
    }

    /** What an alarm does. Runs off the main thread, speech included. */
    static void onAlarm(Context c, String action) {
        Prefs p = new Prefs(c);
        if (SNOOZE.equals(action)) {
            try {
                JSONObject last = new JSONObject(p.p.getString("last_alert", "{}"));
                post(c, ID_WARNING, last.optString("title"), last.optString("body"), last.optBoolean("rain"), false);
                say(c, last.optString("title") + ". " + last.optString("body"));
            } catch (JSONException e) { Log.w("RainAlert", "No alert to repeat"); }
            return;
        }
        List<String> aloud = new ArrayList<>();
        boolean loaded = check(c, TEST.equals(action), aloud);
        for (String s : aloud) say(c, s);
        if (!loaded && !RAIN.equals(action)) {
            Words w = Words.offline();
            show(c, ID_DAILY, w.title(p.language()), w.body(p.language()), false, false);
            retryWhenOnline(c);
        }
    }

    /** Sends whatever is due now, adds what should be spoken to {@code aloud}, and plans the next rain warning. False when the forecast could not be loaded. */
    static synchronized boolean check(Context c, boolean test, List<String> aloud) {
        Prefs p = new Prefs(c);
        ZonedDateTime now = ZonedDateTime.now();
        boolean daily = test || dailyDue(p, now), loaded = false;
        long nextWarning = Long.MAX_VALUE;
        Trip trip = null;
        try { trip = Trip.load(p, 9000); }
        catch (Exception e) { Log.w("RainAlert", "No forecast for the trip", e); }
        for (Prefs.Place at : p.watched()) {
            Forecast f;
            try { f = Net.forecast(at, 9000); }
            catch (Exception e) { Log.w("RainAlert", "Forecast failed for " + at.id, e); continue; }
            if (Prefs.HERE.equals(at.id)) {
                loaded = true;
                if (daily) {
                    if (!test) markDaily(p, now);
                    sendDaily(c, p, f, trip, aloud);
                } else if (trip != null) changed(c, p, trip, now, aloud);
            }
            nextWarning = Math.min(nextWarning, warn(c, p, at.id, f, aloud));
        }
        if (nextWarning != Long.MAX_VALUE) alarm(c, RAIN, nextWarning, false);
        return loaded;
    }

    private static void sendDaily(Context c, Prefs p, Forecast f, Trip trip, List<String> aloud) {
        String lang = p.language();
        Words w = trip == null ? Words.daily(f) : Words.trip(trip);
        boolean rain = trip == null ? f.rainToday() != null : trip.car;
        p.p.edit().putBoolean("said_car", rain).apply();
        post(c, ID_DAILY, w.title(lang), w.body(lang), rain, false);
        aloud.add(w.title(lang) + ". " + w.body(lang));
        if (p.key().isEmpty()) return;
        try { show(c, ID_DAILY, w.title(lang), Net.gemini(p.key(), Net.alertPrompt(f, trip, lang), 8000), false, true); }
        catch (Exception e) { Log.w("RainAlert", "AI wording skipped: " + e.getMessage()); }
    }

    /** After "take your bike", says so once if the trip turns wet or cloudy. */
    static void changed(Context c, Prefs p, Trip t, ZonedDateTime now, List<String> aloud) {
        boolean saidBikeToday = now.toLocalDate().toString().equals(p.p.getString("last_daily", "")) && !p.p.getBoolean("said_car", true);
        if (!saidBikeToday || !t.car || t.tomorrow || p.quiet() && isNight(now.toLocalTime())) return;
        p.p.edit().putBoolean("said_car", true).apply();
        Words w = Words.trip(t);
        post(c, ID_DAILY, w.title(p.language()), w.body(p.language()), true, false);
        aloud.add(w.title(p.language()));
    }

    /** Warns if rain is close; otherwise returns when to look again. Forecasts shift, so nearby starts are one spell. */
    static long warn(Context c, Prefs p, String id, Forecast f, List<String> aloud) {
        Forecast.Rain r = f.next(p.level());
        if (r == null || !r.start.isAfter(f.now)) return Long.MAX_VALUE;
        long start = f.epoch(r.start);
        if (Math.abs(start - p.p.getLong("warned_" + id, 0)) < 180 * MINUTE) return Long.MAX_VALUE;
        if (f.minutesTo(r) > p.lead()) return start - p.lead() * MINUTE;
        p.p.edit().putLong("warned_" + id, start).apply();
        Words w = Words.warning(f, r);
        boolean quiet = p.quiet() && isNight(LocalTime.now());
        post(c, ID_WARNING, w.title(p.language()), w.body(p.language()), true, quiet);
        if (!quiet) aloud.add(w.title(p.language()) + ". " + w.body(p.language()));
        return Long.MAX_VALUE;
    }

    static boolean isNight(LocalTime t) { return t.getHour() >= 23 || t.getHour() < 6; }

    /** Notification, and a saved copy for the alert screen. */
    private static void post(Context c, int id, String title, String body, boolean rain, boolean quiet) {
        Prefs p = new Prefs(c);
        try {
            p.p.edit().putString("last_alert", new JSONObject().put("title", title).put("body", body).put("rain", rain)
                    .put("time", Words.clock(java.time.LocalDateTime.now())).toString()).apply();
        } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
        show(c, id, title, body, quiet, false);
    }

    /** Respects the setting and a phone on silent or vibrate. */
    static void say(Context c, String text) {
        if (new Prefs(c).speak()
                && c.getSystemService(AudioManager.class).getRingerMode() == AudioManager.RINGER_MODE_NORMAL) Speech.say(c, text);
    }

    static PendingIntent open(Context c, boolean alert) {
        return PendingIntent.getActivity(c, alert ? 1 : 2, new Intent(c, MainActivity.class).putExtra("alert", alert)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(LOUD, "Rain alerts", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(SILENT, "Rain alerts at night (no sound)", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(WORK, "Checking the forecast", NotificationManager.IMPORTANCE_MIN));
    }

    private static void show(Context c, int id, String title, String body, boolean quiet, boolean update) {
        channels(c);
        c.getSystemService(NotificationManager.class).notify(id, new Notification.Builder(c, quiet ? SILENT : LOUD)
                .setSmallIcon(R.drawable.ic_rain).setColor(0xFF17324D).setContentTitle(title).setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body)).setContentIntent(open(c, true))
                .setVisibility(Notification.VISIBILITY_PUBLIC).setAutoCancel(true).setOnlyAlertOnce(update).build());
    }
}
