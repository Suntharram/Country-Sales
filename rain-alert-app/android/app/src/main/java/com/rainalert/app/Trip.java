package com.rainalert.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Home, the road between, and Work. Bike only if all of them stay dry (and, unless switched off, without thick cloud)
 * during the travel hours. Otherwise the car.
 */
final class Trip {
    static final int CLEAR = 0, CLOUDY = 1, RAIN = 2;
    static final int THICK_CLOUD = 70;
    static final double DROPS_MM = 0.1; // even light drops count on a bike
    private static final double STEP_KM = 4;
    private static final int MAX_STEPS = 7;

    static final class Stop {
        final Prefs.Place at; // name is "" until looked up
        final double km;
        int state = CLEAR, chance = Forecast.UNKNOWN;
        LocalDateTime when; // first hour of that state

        Stop(Prefs.Place at, double km) { this.at = at; this.km = km; }

        void judge(Forecast f, LocalDate day, int from, int until) {
            for (Forecast.Hour h : f.all) {
                if (!h.start.toLocalDate().equals(day) || h.start.getHour() < from || h.start.getHour() >= until) continue;
                int s = h.chance >= Forecast.RAIN_CHANCE || h.mm >= DROPS_MM ? RAIN : h.cloud >= THICK_CLOUD ? CLOUDY : CLEAR;
                if (s > state) { state = s; when = h.start; }
                chance = Math.max(chance, h.chance);
            }
        }
    }

    final List<Stop> stops;
    final boolean tomorrow, car;

    Trip(List<Stop> stops, List<Forecast> forecasts, int from, int until, boolean cloudyMeansCar) {
        this.stops = stops;
        LocalDateTime now = forecasts.get(0).now;
        tomorrow = now.getHour() >= until; // today's travel is over
        LocalDate day = now.toLocalDate().plusDays(tomorrow ? 1 : 0);
        for (int i = 0; i < stops.size(); i++) stops.get(i).judge(forecasts.get(i), day, from, until);
        int worst = worst().state;
        car = worst == RAIN || worst == CLOUDY && cloudyMeansCar;
    }

    /** The first stop with the worst weather. */
    Stop worst() {
        Stop w = stops.get(0);
        for (Stop s : stops) if (s.state > w.state) w = s;
        return w;
    }

    Stop home() { return stops.get(0); }
    Stop work() { return stops.get(stops.size() - 1); }

    Stop worstBetween() {
        Stop w = null;
        for (Stop s : stops.subList(1, stops.size() - 1)) if (w == null || s.state > w.state) w = s;
        return w;
    }

    JSONObject json(String language) throws JSONException {
        Words w = Words.trip(this);
        JSONArray list = new JSONArray();
        for (Stop s : stops) list.put(new JSONObject().put("name", s.at.name).put("km", Math.round(s.km)).put("state", s.state)
                .put("time", s.when == null ? "" : Words.clock(s.when)).put("chance", s.chance));
        return new JSONObject().put("car", car).put("state", worst().state).put("tomorrow", tomorrow).put("title", w.title("en"))
                .put("vehicle", car ? "Take your car." : "Take your bike.").put("stops", list);
    }

    // ---- The road, kept until Home or Work changes

    /** Null when Home or Work is not chosen yet. */
    static Trip load(Prefs p, int timeoutMs) throws Exception {
        Prefs.Place home = p.place(Prefs.HOME), work = p.place(Prefs.WORK);
        if (home == null || work == null) return null;
        List<Stop> stops = road(p, home, work, timeoutMs);
        List<Prefs.Place> places = new ArrayList<>();
        for (Stop s : stops) places.add(s.at);
        return new Trip(stops, Net.forecasts(places, timeoutMs), p.from(), p.until(), p.cloudyMeansCar());
    }

    private static String key(Prefs.Place home, Prefs.Place work) {
        return home.lat + "," + home.lon + ">" + work.lat + "," + work.lon;
    }

    private static synchronized List<Stop> road(Prefs p, Prefs.Place home, Prefs.Place work, int timeoutMs) throws JSONException {
        JSONObject saved = new JSONObject(p.p.getString("road", "{}"));
        List<Stop> stops = new ArrayList<>();
        if (key(home, work).equals(saved.optString("key"))) {
            JSONArray a = saved.getJSONArray("stops");
            for (int i = 0; i < a.length(); i++) {
                JSONObject s = a.getJSONObject(i);
                stops.add(new Stop(new Prefs.Place("road", s.getString("name"), s.getDouble("lat"), s.getDouble("lon")), s.getDouble("km")));
            }
        } else {
            try {
                stops = split(Net.road(home, work, timeoutMs));
                save(p, key(home, work), stops);
            } catch (Exception e) { // no road service: a straight line still crosses the same sky
                stops = split(List.of(new double[]{home.lat, home.lon}, new double[]{work.lat, work.lon}));
            }
        }
        stops.set(0, new Stop(new Prefs.Place(Prefs.HOME, home.name, home.lat, home.lon), 0));
        stops.set(stops.size() - 1, new Stop(new Prefs.Place(Prefs.WORK, work.name, work.lat, work.lon), stops.get(stops.size() - 1).km));
        return stops;
    }

    private static void save(Prefs p, String key, List<Stop> stops) throws JSONException {
        JSONArray a = new JSONArray();
        for (Stop s : stops) a.put(new JSONObject().put("name", s.at.name).put("lat", s.at.lat).put("lon", s.at.lon).put("km", s.km));
        p.p.edit().putString("road", new JSONObject().put("key", key).put("stops", a).toString()).apply();
    }

    /** Points about every 4 km along the line, both ends included. */
    static List<Stop> split(List<double[]> line) {
        double total = 0;
        for (int i = 1; i < line.size(); i++) total += km(line.get(i - 1), line.get(i));
        int steps = (int) Math.max(2, Math.min(MAX_STEPS, Math.ceil(total / STEP_KM)));
        List<Stop> out = new ArrayList<>();
        double done = 0;
        int seg = 1;
        for (int n = 0; n <= steps; n++) {
            double want = total * n / steps;
            while (seg < line.size() - 1 && done + km(line.get(seg - 1), line.get(seg)) < want) done += km(line.get(seg - 1), line.get(seg++));
            double[] a = line.get(seg - 1), b = line.get(seg);
            double length = km(a, b), part = length == 0 ? 0 : Math.min(1, (want - done) / length);
            out.add(new Stop(new Prefs.Place("road", "", a[0] + (b[0] - a[0]) * part, a[1] + (b[1] - a[1]) * part), want));
        }
        return out;
    }

    static double km(double[] a, double[] b) {
        double x = Math.toRadians(b[1] - a[1]) * Math.cos(Math.toRadians((a[0] + b[0]) / 2)), y = Math.toRadians(b[0] - a[0]);
        return Math.sqrt(x * x + y * y) * 6371;
    }

    /** Looks up area names for the road once, slowly, as the free map service asks. Runs in the background. */
    static void nameRoad(Prefs p) throws Exception {
        JSONObject road = new JSONObject(p.p.getString("road", "{}"));
        JSONArray stops = road.optJSONArray("stops");
        if (stops == null) return;
        for (int i = 1; i < stops.length() - 1; i++) {
            JSONObject s = stops.getJSONObject(i);
            if (!s.getString("name").isEmpty()) continue;
            s.put("name", Net.areaName(s.getDouble("lat"), s.getDouble("lon")));
            Thread.sleep(1100);
        }
        JSONObject latest = new JSONObject(p.p.getString("road", "{}"));
        if (road.getString("key").equals(latest.optString("key"))) p.p.edit().putString("road", road.toString()).apply();
    }

    @Override public String toString() {
        StringBuilder out = new StringBuilder();
        for (Stop s : stops) out.append(String.format(Locale.ENGLISH, "%s at %.0f km: %s%s\n",
                s == home() ? "Home" : s == work() ? "Work" : s.at.name.isEmpty() ? "On the way" : s.at.name, s.km,
                s.state == RAIN ? "rain" : s.state == CLOUDY ? "thick cloud" : "dry",
                s.when == null ? "" : " from " + Words.clock(s.when)));
        return out.toString();
    }
}
