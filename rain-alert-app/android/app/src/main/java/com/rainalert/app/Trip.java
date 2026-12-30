package com.rainalert.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Home, the road between, and Work. Bike only if all of them stay dry (and, unless switched off, without thick cloud)
 * during the travel hours. Otherwise the car.
 */
final class Trip {
    static final int CLEAR = 0, CLOUDY = 1, RAIN = 2;
    static final int THICK_CLOUD = 70;
    static final double DROPS_MM = 0.1; // even light drops count on a bike
    /** How far from the road an area's centre, or a mall, may be to count as passed. */
    private static final double AREA_KM = 0.9, LANDMARK_KM = 0.3;
    private static final double APART_KM = 0.6, END_KM = 0.8, GAP_KM = 7;
    /** Areas looked at, and areas shown. */
    private static final int MAX_AREAS = 12, SHOWN = 5;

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
                .put("time", s.when == null ? "" : Words.clock(s.when)).put("chance", s.chance)
                .put("lat", s.at.lat).put("lon", s.at.lon));
        return new JSONObject().put("car", car).put("state", worst().state).put("tomorrow", tomorrow).put("title", w.title("en"))
                .put("vehicle", car ? "Take your car." : "Take your bike.").put("stops", list);
    }

    // ---- The roads, kept until Home or Work changes

    /** One way to drive, as the map service gives it. Minutes are 0 when it gives no believable time. */
    static final class Route {
        final int minutes;
        final double km;
        final List<double[]> line; // latitude, longitude
        List<Stop> stops;
        String through = ""; // the place the person added, if this road was made for it

        Route(int minutes, double km, List<double[]> line) { this.minutes = minutes; this.km = km; this.line = line; }
    }

    /** A named area, or a mall, which people use as a landmark. */
    static final class Area {
        final String name;
        final double lat, lon;
        final boolean landmark;
        Area(String name, double lat, double lon, boolean landmark) { this.name = name; this.lat = lat; this.lon = lon; this.landmark = landmark; }
    }

    /** The trip on the chosen road. Null when Home or Work is not chosen yet. */
    static Trip load(Prefs p, int timeoutMs) throws Exception {
        Prefs.Place home = p.place(Prefs.HOME), work = p.place(Prefs.WORK);
        if (home == null || work == null) return null;
        List<Route> all = roads(p, home, work, p.place(Prefs.VIA), timeoutMs);
        return check(p, List.of(all.get(Math.min(p.route(), all.size() - 1))), timeoutMs).get(0);
    }

    /** Every road with its own weather, for the screen. */
    static JSONObject all(Prefs p, int timeoutMs) throws Exception {
        Prefs.Place home = p.place(Prefs.HOME), work = p.place(Prefs.WORK);
        if (home == null || work == null) return null;
        List<Route> roads = roads(p, home, work, p.place(Prefs.VIA), timeoutMs);
        List<Trip> trips = check(p, roads, timeoutMs);
        JSONArray out = new JSONArray();
        for (int i = 0; i < roads.size(); i++) out.put(trips.get(i).json(p.language()).put("minutes", roads.get(i).minutes)
                .put("km", Math.round(roads.get(i).km)).put("via", via(roads, i)).put("mine", !roads.get(i).through.isEmpty())
                .put("line", pack(roads.get(i).line)));
        return new JSONObject().put("chosen", Math.min(p.route(), roads.size() - 1)).put("routes", out);
    }

    private static List<Trip> check(Prefs p, List<Route> roads, int timeoutMs) throws Exception {
        List<Prefs.Place> places = new ArrayList<>();
        for (Route r : roads) for (Stop s : r.stops) places.add(s.at);
        List<Forecast> forecasts = Net.forecasts(places, timeoutMs);
        List<Trip> out = new ArrayList<>();
        int from = 0;
        for (Route r : roads) {
            out.add(new Trip(r.stops, forecasts.subList(from, from + r.stops.size()), p.from(), p.until(), p.cloudyMeansCar()));
            from += r.stops.size();
        }
        return out;
    }

    /** An area that only this road passes, nearest its middle, to tell the roads apart. */
    static String via(List<Route> roads, int index) {
        Route r = roads.get(index);
        if (!r.through.isEmpty()) return r.through;
        String best = "";
        double bestScore = Double.MAX_VALUE;
        for (Stop s : r.stops.subList(1, r.stops.size() - 1)) {
            if (s.at.name.isEmpty()) continue;
            double score = Math.abs(s.km - r.km / 2);
            for (Route other : roads) if (other != r) for (Stop o : other.stops) if (o.at.name.equals(s.at.name)) score += 1000;
            if (score < bestScore) { bestScore = score; best = s.at.name; }
        }
        return best;
    }

    private static String key(Prefs.Place home, Prefs.Place work, Prefs.Place via) {
        return "4.2 " + home.lat + "," + home.lon + ">" + work.lat + "," + work.lon + (via == null ? "" : ">" + via.lat + "," + via.lon);
    }

    /** Enough points to draw the road on a small map. */
    private static JSONArray pack(List<double[]> line) throws JSONException {
        JSONArray out = new JSONArray();
        int step = Math.max(1, line.size() / 150);
        for (int i = 0; i < line.size(); i++) if (i % step == 0 || i == line.size() - 1)
            out.put(new JSONArray().put(Math.round(line.get(i)[0] * 1e5) / 1e5).put(Math.round(line.get(i)[1] * 1e5) / 1e5));
        return out;
    }

    private static synchronized List<Route> roads(Prefs p, Prefs.Place home, Prefs.Place work, Prefs.Place via, int timeoutMs) throws JSONException {
        JSONObject saved = new JSONObject(p.p.getString("roads", "{}"));
        boolean same = key(home, work, via).equals(saved.optString("key"));
        List<Route> roads = new ArrayList<>();
        if (same && saved.optBoolean("named")) {
            JSONArray a = saved.getJSONArray("routes");
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = a.getJSONObject(i);
                Route route = new Route(r.getInt("minutes"), r.getDouble("km"), new ArrayList<>());
                route.through = r.optString("through");
                for (int j = 0; j < r.getJSONArray("line").length(); j++)
                    route.line.add(new double[]{r.getJSONArray("line").getJSONArray(j).getDouble(0), r.getJSONArray("line").getJSONArray(j).getDouble(1)});
                route.stops = new ArrayList<>();
                for (int j = 0; j < r.getJSONArray("stops").length(); j++) {
                    JSONObject s = r.getJSONArray("stops").getJSONObject(j);
                    route.stops.add(new Stop(new Prefs.Place("road", s.getString("name"), s.getDouble("lat"), s.getDouble("lon")), s.getDouble("km")));
                }
                roads.add(route);
            }
        } else {
            boolean named = false;
            try {
                roads = Net.roads(home, work, via, timeoutMs);
            } catch (Exception e) { // no road service: a straight line still crosses the same sky
                List<double[]> line = List.of(new double[]{home.lat, home.lon}, new double[]{work.lat, work.lon});
                roads.add(new Route(0, km(line.get(0), line.get(1)), line));
            }
            List<Area> areas = new ArrayList<>();
            if (roads.get(0).line.size() > 2) try { areas = Net.areas(roads); named = true; }
            catch (Exception e) { android.util.Log.w("RainAlert", "No area names yet", e); } // tried again next time
            for (Route r : roads) r.stops = stops(r.line, areas);
            // The backup road service gives no time; ask the better one again next time.
            if (named && roads.get(0).minutes > 0) save(p, key(home, work, via), roads);
        }
        for (Route r : roads) {
            Stop last = r.stops.get(r.stops.size() - 1);
            r.stops.set(0, new Stop(new Prefs.Place(Prefs.HOME, home.name, home.lat, home.lon), 0));
            r.stops.set(r.stops.size() - 1, new Stop(new Prefs.Place(Prefs.WORK, work.name, work.lat, work.lon), last.km));
        }
        return roads;
    }

    private static void save(Prefs p, String key, List<Route> roads) throws JSONException {
        JSONArray routes = new JSONArray();
        for (Route r : roads) {
            JSONArray a = new JSONArray();
            for (Stop s : r.stops) a.put(new JSONObject().put("name", s.at.name).put("lat", s.at.lat).put("lon", s.at.lon).put("km", s.km));
            routes.put(new JSONObject().put("minutes", r.minutes).put("km", r.km).put("through", r.through)
                    .put("line", pack(r.line)).put("stops", a));
        }
        p.p.edit().putString("roads", new JSONObject().put("key", key).put("named", true).put("routes", routes).toString()).apply();
    }

    /** Both ends, the areas the road really passes in driving order, and plain points where there is a long gap. */
    static List<Stop> stops(List<double[]> line, List<Area> areas) {
        double[] at = new double[line.size()]; // km from the start
        for (int i = 1; i < at.length; i++) at[i] = at[i - 1] + km(line.get(i - 1), line.get(i));
        double total = at[at.length - 1];

        List<Stop> near = new ArrayList<>();
        Map<Stop, Double> off = new HashMap<>();
        for (Area a : areas) {
            double best = Double.MAX_VALUE, where = 0;
            double[] point = null;
            for (int i = 1; i < at.length; i++) {
                double[] c = closest(line.get(i - 1), line.get(i), a.lat, a.lon);
                double d = km(c, new double[]{a.lat, a.lon});
                if (d < best) { best = d; point = c; where = at[i - 1] + km(line.get(i - 1), c); }
            }
            if (point == null || best > (a.landmark ? LANDMARK_KM : AREA_KM) || where < END_KM || total - where < END_KM) continue;
            Stop s = new Stop(new Prefs.Place("road", a.name, point[0], point[1]), where);
            near.add(s);
            off.put(s, a.landmark ? 0 : best);
        }
        near.sort(Comparator.comparing(off::get)); // the ones right on the road first
        List<Stop> out = new ArrayList<>();
        for (Stop s : near) {
            Stop beside = null;
            boolean known = false;
            for (Stop o : out) {
                known |= (", " + o.at.name + ",").contains(", " + s.at.name + ",");
                if (Math.abs(o.km - s.km) < APART_KM && (beside == null || Math.abs(o.km - s.km) < Math.abs(beside.km - s.km))) beside = o;
            }
            if (known) continue;
            if (beside == null) { if (out.size() < MAX_AREAS) out.add(s); }
            else if (!beside.at.name.contains(", ")) // two areas meet here: people may know either name
                out.set(out.indexOf(beside), new Stop(new Prefs.Place("road", beside.at.name + ", " + s.at.name, beside.at.lat, beside.at.lon), beside.km));
        }
        out.add(new Stop(new Prefs.Place("road", "", line.get(0)[0], line.get(0)[1]), 0));
        double[] end = line.get(line.size() - 1);
        out.add(new Stop(new Prefs.Place("road", "", end[0], end[1]), total));
        out.sort(Comparator.comparingDouble(s -> s.km));
        while (out.size() > SHOWN + 2) { // leave out the one with the closest neighbours, so the rest stay spread out
            int drop = 1;
            for (int i = 2; i < out.size() - 1; i++)
                if (out.get(i + 1).km - out.get(i - 1).km < out.get(drop + 1).km - out.get(drop - 1).km) drop = i;
            out.remove(drop);
        }
        List<Stop> all = new ArrayList<>(out);
        for (int i = 1; i < out.size(); i++) {
            double from = out.get(i - 1).km, gap = out.get(i).km - from;
            int parts = out.size() == 2 ? Math.max(2, (int) Math.ceil(gap / 4)) : (int) Math.max(1, Math.ceil(gap / GAP_KM)); // no area known: plain points
            parts = Math.min(parts, MAX_AREAS);
            for (int n = 1; n < parts; n++) all.add(point(line, at, from + gap * n / parts));
        }
        all.sort(Comparator.comparingDouble(s -> s.km));
        return all;
    }

    private static Stop point(List<double[]> line, double[] at, double want) {
        int i = 1;
        while (i < at.length - 1 && at[i] < want) i++;
        double[] a = line.get(i - 1), b = line.get(i);
        double length = at[i] - at[i - 1], part = length == 0 ? 0 : (want - at[i - 1]) / length;
        return new Stop(new Prefs.Place("road", "", a[0] + (b[0] - a[0]) * part, a[1] + (b[1] - a[1]) * part), want);
    }

    /** The point of the piece a-b that is closest to a position. */
    private static double[] closest(double[] a, double[] b, double lat, double lon) {
        double k = Math.cos(Math.toRadians(lat)), x = (b[1] - a[1]) * k, y = b[0] - a[0], len = x * x + y * y;
        double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((lon - a[1]) * k * x + (lat - a[0]) * y) / len));
        return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
    }

    static double km(double[] a, double[] b) {
        double x = Math.toRadians(b[1] - a[1]) * Math.cos(Math.toRadians((a[0] + b[0]) / 2)), y = Math.toRadians(b[0] - a[0]);
        return Math.sqrt(x * x + y * y) * 6371;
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
