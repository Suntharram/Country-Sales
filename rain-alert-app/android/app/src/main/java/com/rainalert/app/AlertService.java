package com.rainalert.app;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps the phone awake for the few seconds a check takes. */
public class AlertService extends Service {
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Alerts.channels(this);
        Notification n = new Notification.Builder(this, Alerts.WORK).setSmallIcon(R.drawable.ic_rain)
                .setContentTitle("Checking the rain forecast").build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(Alerts.ID_WORKING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        else startForeground(Alerts.ID_WORKING, n);
        PowerManager.WakeLock lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rainalert:check");
        lock.acquire(150_000);
        String action = intent == null ? Alerts.RAIN : intent.getAction();
        io.execute(() -> {
            try { Alerts.onAlarm(getApplicationContext(), action); }
            finally {
                if (lock.isHeld()) lock.release();
                stopSelf(startId);
            }
        });
        return START_NOT_STICKY;
    }

    @Override public void onTimeout(int startId) { stopSelf(); }
    @Override public void onDestroy() { io.shutdown(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
