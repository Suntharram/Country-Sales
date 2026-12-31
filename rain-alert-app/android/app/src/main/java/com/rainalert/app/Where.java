package com.rainalert.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.provider.Settings;

import androidx.core.location.LocationManagerCompat;

import com.google.android.gms.common.api.ResolvableApiException;
import com.google.android.gms.location.CurrentLocationRequest;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.LocationSettingsRequest;
import com.google.android.gms.location.Priority;

/** Finds the phone: asks for permission, then to turn location on, then reads the position. */
final class Where {
    static final int PERMISSION = 2, TURN_ON = 6;
    /** How it ended. BLOCKED: the phone no longer shows the question, so its settings page was opened. */
    static final String OK = "ok", DENIED = "denied", BLOCKED = "blocked", OFF = "off", FAILED = "failed";

    interface Then { void go(String result, Location at); }

    private final Activity activity;
    private Then waiting;

    Where(Activity activity) { this.activity = activity; }

    private boolean has(String permission) { return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }

    private boolean permitted() { return has(Manifest.permission.ACCESS_COARSE_LOCATION); }

    private boolean on() { return LocationManagerCompat.isLocationEnabled(activity.getSystemService(LocationManager.class)); }

    /** Without asking anything; for keeping the place up to date. */
    void quietly(Then then) {
        if (!permitted()) then.go(DENIED, null);
        else if (!on()) then.go(OFF, null);
        else read(then);
    }

    void ask(Then then) {
        end(FAILED, null); // a newer question replaces one still waiting
        waiting = then;
        if (permitted()) turnOn();
        else activity.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, PERMISSION);
    }

    void onPermission() {
        if (waiting == null) return;
        if (permitted()) turnOn();
        else if (activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) end(DENIED, null);
        else {
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.getPackageName(), null)));
            end(BLOCKED, null);
        }
    }

    /** Google's small "turn on location" question, right over the app. */
    private void turnOn() {
        LocationSettingsRequest wanted = new LocationSettingsRequest.Builder().setAlwaysShow(true)
                .addLocationRequest(new LocationRequest.Builder(priority(), 10_000).build()).build();
        LocationServices.getSettingsClient(activity).checkLocationSettings(wanted)
                .addOnSuccessListener(activity, ok -> read(this::end))
                .addOnFailureListener(activity, e -> {
                    if (e instanceof ResolvableApiException && !on()) {
                        try { ((ResolvableApiException) e).startResolutionForResult(activity, TURN_ON); return; }
                        catch (IntentSender.SendIntentException ignored) { }
                    }
                    if (on()) read(this::end);
                    else { open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); end(OFF, null); }
                });
    }

    void onTurnedOn(boolean yes) {
        if (waiting == null) return;
        if (yes || on()) read(this::end); else end(OFF, null);
    }

    private int priority() {
        return has(Manifest.permission.ACCESS_FINE_LOCATION) ? Priority.PRIORITY_HIGH_ACCURACY : Priority.PRIORITY_BALANCED_POWER_ACCURACY;
    }

    @SuppressWarnings("MissingPermission") // checked by every caller
    private void read(Then then) {
        FusedLocationProviderClient client = LocationServices.getFusedLocationProviderClient(activity);
        CurrentLocationRequest now = new CurrentLocationRequest.Builder().setPriority(priority())
                .setMaxUpdateAgeMillis(120_000).setDurationMillis(15_000).build();
        client.getCurrentLocation(now, null).addOnCompleteListener(activity, t -> {
            if (t.isSuccessful() && t.getResult() != null) { then.go(OK, t.getResult()); return; }
            client.getLastLocation().addOnCompleteListener(activity, last -> { // indoors: the last known place is close enough
                Location l = last.isSuccessful() ? last.getResult() : null;
                then.go(l == null ? FAILED : OK, l);
            });
        });
    }

    private void end(String result, Location at) {
        Then then = waiting;
        waiting = null;
        if (then != null) then.go(result, at);
    }

    private void open(Intent i) {
        try { activity.startActivity(i); } catch (android.content.ActivityNotFoundException ignored) { }
    }
}
