package com.rainalert.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Context c = context.getApplicationContext();
        Alerts.schedule(c); // next day's alarm, or restore it after a restart or clock change
        if (!Alerts.ACTION.equals(intent.getAction())) return;
        PendingResult done = goAsync();
        new Thread(() -> {
            try {
                if (!Alerts.check(c, 8000, 5000)) {
                    Alerts.show(c, "Rain check is waiting for internet",
                            "Today's forecast could not be loaded yet. It will try again when you are online.");
                    Alerts.retryWhenOnline(c);
                }
            } finally {
                done.finish();
            }
        }).start();
    }
}
