package com.rainalert.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings, kept in the app's private storage on this phone. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) { p = c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    String key() { return p.getString("key", ""); }
    void key(String v) { p.edit().putString("key", v).apply(); }
    String account() { return p.getString("account", ""); }
    void account(String v) { p.edit().putString("account", v).apply(); }
    boolean isWelcomed() { return p.getBoolean("welcomed", false) || !key().isEmpty(); }
    void welcomed() { p.edit().putBoolean("welcomed", true).apply(); }
    int hour() { return p.getInt("hour", 8); }
    int minute() { return p.getInt("minute", 0); }
    void time(int h, int m) { p.edit().putInt("hour", h).putInt("minute", m).apply(); }
    String place() { return p.getString("place", "Chennai"); }
    double lat() { return Double.parseDouble(p.getString("lat", "13.0827")); }
    double lon() { return Double.parseDouble(p.getString("lon", "80.2707")); }
    void place(String name, double lat, double lon) {
        p.edit().putString("place", name).putString("lat", "" + lat).putString("lon", "" + lon).apply();
    }
}
