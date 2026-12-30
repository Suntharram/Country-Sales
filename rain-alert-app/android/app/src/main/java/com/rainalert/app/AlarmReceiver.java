package com.rainalert.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Context c = context.getApplicationContext();
        Alerts.schedule(c); // the next day's alarm, or restored after a restart, update or clock change
        String action = intent.getAction();
        if (action == null || !action.startsWith("com.rainalert.app.")) return;
        try {
            c.startForegroundService(new Intent(c, AlertService.class).setAction(action));
        } catch (RuntimeException e) { // not allowed right now: do it here, within the shorter time a receiver has
            Log.w("RainAlert", "Service not allowed", e);
            PendingResult done = goAsync();
            new Thread(() -> { try { Alerts.onAlarm(c, action); } finally { done.finish(); } }).start();
        }
    }
}
