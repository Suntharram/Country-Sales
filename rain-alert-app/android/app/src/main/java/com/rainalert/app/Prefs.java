package com.rainalert.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Settings, kept in the app's private storage on this phone. */
final class Prefs {
    static final class Place {
        final String id, name;
        final double lat, lon;
        Place(String id, String name, double lat, double lon) { this.id = id; this.name = name; this.lat = lat; this.lon = lon; }
    }

    /** The phone's area, and the start and destination of the trip. The last two keep their first names, so saved places stay. */
    static final String HERE = "here", HOME = "home", WORK = "work";
    private static final int RECENT = 6;
    /** A place the person wants to drive through on the way. */
    static final String VIA = "via";
    final SharedPreferences p;

    Prefs(Context c) { p = c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    String key() { return p.getString("key", ""); }
    void key(String v) { p.edit().putString("key", v).apply(); }
    String account() { return p.getString("account", ""); }
    boolean welcomed() { return p.getBoolean("welcomed", false) || !key().isEmpty(); }
    int hour() { return p.getInt("hour", 8); }
    int minute() { return p.getInt("minute", 0); }
    int lead() { return p.getInt("lead", 30); }
    /** Light by default, so that no rain is missed. */
    String level() { return p.getString("level", "Light"); }
    /** "ta", "en" or "both". */
    String language() { return p.getString("language", "ta"); }
    boolean speak() { return p.getBoolean("speak", true); }
    boolean quiet() { return p.getBoolean("quiet", true); }
    /** Travel hours, as whole hours of the day. */
    int from() { return p.getInt("from", 8); }
    int until() { return p.getInt("until", 21); }
    /** Which of the roads is taken; 0 is the quickest. */
    int route() { return p.getInt("route", 0); }
    boolean cloudyMeansCar() { return p.getBoolean("cloudy_car", true); }
    boolean on(String id) { return HERE.equals(id) || p.getBoolean(id + "_on", true); }

    /** The main place falls back to Chennai; start and destination are null until chosen. */
    Place place(String id) {
        String prefix = HERE.equals(id) ? "" : id + "_";
        String name = p.getString(prefix + "place", HERE.equals(id) ? "Chennai" : null);
        if (name == null) return null;
        return new Place(id, name, Double.parseDouble(p.getString(prefix + "lat", "13.0827")),
                Double.parseDouble(p.getString(prefix + "lon", "80.2707")));
    }

    void place(String id, String name, double lat, double lon) {
        String prefix = HERE.equals(id) ? "" : id + "_";
        p.edit().putString(prefix + "place", name).putString(prefix + "lat", "" + lat)
                .putString(prefix + "lon", "" + lon).remove("warned_" + id).apply();
    }

    /** Turns the trip around. */
    void swap() {
        Place from = place(HOME), to = place(WORK);
        if (from == null || to == null) return;
        place(HOME, to.name, to.lat, to.lon);
        place(WORK, from.name, from.lat, from.lon);
        if (route() != 9) p.edit().putInt("route", 0).apply(); // the roads back are in another order
    }

    JSONArray recent() {
        try { return new JSONArray(p.getString("recent", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    /** Puts a chosen place on top of the recent ones. */
    void remember(String name, double lat, double lon) {
        JSONArray old = recent(), out = new JSONArray();
        try {
            out.put(new JSONObject().put("name", name).put("lat", lat).put("lon", lon));
            for (int i = 0; i < old.length() && out.length() < RECENT; i++)
                if (!old.getJSONObject(i).getString("name").equals(name)) out.put(old.get(i));
        } catch (JSONException e) { return; }
        p.edit().putString("recent", out.toString()).apply();
    }

    /** Places to warn about. The start is often where the phone is, and must not warn twice. */
    List<Place> watched() {
        List<Place> out = new ArrayList<>();
        for (String id : new String[]{HERE, HOME, WORK}) {
            Place at = place(id);
            if (at != null && on(id) && out.stream().noneMatch(o -> Trip.km(new double[]{o.lat, o.lon}, new double[]{at.lat, at.lon}) < 1)) out.add(at);
        }
        return out;
    }

    JSONObject json() throws JSONException {
        JSONObject o = new JSONObject().put("welcomed", welcomed()).put("hour", hour()).put("minute", minute())
                .put("lead", lead()).put("level", level()).put("language", language()).put("speak", speak())
                .put("quiet", quiet()).put("from", from()).put("until", until()).put("cloudy_car", cloudyMeansCar()).put("hasKey", !key().isEmpty()).put("account", account()).put("recent", recent());
        for (String id : new String[]{HERE, HOME, WORK, VIA}) {
            Place at = place(id);
            o.put(id, at == null ? "" : at.name).put(id + "_on", on(id));
            if (at != null) o.put(id + "_lat", at.lat).put(id + "_lon", at.lon);
        }
        return o;
    }
}
