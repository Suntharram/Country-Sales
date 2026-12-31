package com.rainalert.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** All network calls. Weather: Open-Meteo, with MET Norway as backup. Maps: OpenStreetMap (no keys). AI: Gemini with the user's own key. */
final class Net {
    static final class HttpError extends IOException {
        final int code;
        HttpError(int code, String message) { super(message); this.code = code; }
    }

    private static final String[] MODELS = {"gemini-flash-latest", "gemini-flash-lite-latest", "gemini-2.5-flash"};

    static String http(String url, String key, String body, int timeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setRequestProperty("User-Agent", "RainAlertApp/4.3");
            if (key != null) c.setRequestProperty("x-goog-api-key", key);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            String text = read(code < 400 ? c.getInputStream() : c.getErrorStream());
            if (code >= 400) throw new HttpError(code, errorText(text, code));
            return text;
        } finally {
            c.disconnect();
        }
    }

    static String read(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String errorText(String text, int code) {
        try { return new JSONObject(text).getJSONObject("error").getString("message"); }
        catch (Exception e) { return "Server error " + code; }
    }

    static Forecast forecast(Prefs.Place at, int timeoutMs) throws Exception { return forecasts(List.of(at), timeoutMs).get(0); }

    /** One forecast per place, in the same order. Places within about 1 km share one, as the weather models are coarser than that. */
    static List<Forecast> forecasts(List<Prefs.Place> places, int timeoutMs) throws Exception {
        Map<String, Integer> spots = new LinkedHashMap<>();
        List<Prefs.Place> asked = new ArrayList<>();
        List<Integer> index = new ArrayList<>();
        for (Prefs.Place at : places) {
            String spot = String.format(Locale.US, "%.2f,%.2f", at.lat, at.lon);
            if (!spots.containsKey(spot)) { spots.put(spot, asked.size()); asked.add(at); }
            index.add(spots.get(spot));
        }
        List<Forecast> got = fetch(asked, timeoutMs), out = new ArrayList<>();
        for (int i : index) out.add(got.get(i));
        return out;
    }

    private static List<Forecast> fetch(List<Prefs.Place> places, int timeoutMs) throws Exception {
        Instant now = Instant.now();
        List<Forecast> out = new ArrayList<>();
        try {
            StringBuilder lat = new StringBuilder(), lon = new StringBuilder();
            for (Prefs.Place at : places) {
                lat.append(lat.length() == 0 ? "" : ",").append(String.format(Locale.US, "%.3f", at.lat));
                lon.append(lon.length() == 0 ? "" : ",").append(String.format(Locale.US, "%.3f", at.lon));
            }
            String json = http("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                    + "&hourly=precipitation_probability,precipitation,cloud_cover_low,cloud_cover_mid"
                    + "&minutely_15=precipitation&timezone=auto&forecast_days=2", null, null, timeoutMs).trim();
            // Several places come back as a list, a single one does not.
            JSONArray all = json.startsWith("[") ? new JSONArray(json) : new JSONArray().put(new JSONObject(json));
            for (int i = 0; i < places.size(); i++) out.add(Forecast.openMeteo(all.getJSONObject(i), places.get(i).name, now));
            return out;
        } catch (Exception first) { // Its daily limit is per internet address, which mobile networks share.
            out.clear();
            ExecutorService pool = Executors.newFixedThreadPool(4); // one after another would be slow
            try {
                List<Future<Forecast>> parts = new ArrayList<>();
                for (Prefs.Place at : places) parts.add(pool.submit(() -> Forecast.metNorway(http(String.format(Locale.US,
                        "https://api.met.no/weatherapi/locationforecast/2.0/complete?lat=%.3f&lon=%.3f", at.lat, at.lon), null, null, timeoutMs),
                        at.name, now, ZoneId.systemDefault().getRules().getOffset(now))));
                for (Future<Forecast> part : parts) out.add(part.get());
                return out;
            } catch (Exception second) { throw first; }
            finally { pool.shutdownNow(); }
        }
    }

    /** Up to three ways to drive, the quickest first, then one through the extra place. The times are typical ones, without live traffic. */
    static List<Trip.Route> roads(Prefs.Place a, Prefs.Place b, Prefs.Place via, int timeoutMs) throws Exception {
        List<Trip.Route> out = new ArrayList<>();
        try {
            out.addAll(valhalla(a, null, b, timeoutMs));
            if (via != null) try { out.addAll(valhalla(a, via, b, timeoutMs)); }
            catch (Exception e) { android.util.Log.w("RainAlert", "No road through " + via.name, e); }
        } catch (Exception e) { out.clear(); }
        if (out.isEmpty()) {
            JSONArray routes = new JSONObject(http(String.format(Locale.US, "https://router.project-osrm.org/route/v1/driving/%.5f,%.5f;%.5f,%.5f"
                    + "?alternatives=2&overview=full&geometries=geojson", a.lon, a.lat, b.lon, b.lat), null, null, timeoutMs)).getJSONArray("routes");
            for (int i = 0; i < routes.length(); i++) {
                JSONArray c = routes.getJSONObject(i).getJSONObject("geometry").getJSONArray("coordinates");
                List<double[]> line = new ArrayList<>();
                for (int j = 0; j < c.length(); j++) line.add(new double[]{c.getJSONArray(j).getDouble(1), c.getJSONArray(j).getDouble(0)});
                // Its times assume empty roads, far too short for a city, so none is shown.
                if (line.size() > 1) out.add(new Trip.Route(0, routes.getJSONObject(i).getDouble("distance") / 1000, line));
            }
        }
        if (out.isEmpty()) throw new IOException("No road");
        return out;
    }

    private static List<Trip.Route> valhalla(Prefs.Place a, Prefs.Place via, Prefs.Place b, int timeoutMs) throws Exception {
        String at = "{\"lat\":%.5f,\"lon\":%.5f%s}";
        String ask = "{\"locations\":[" + String.format(Locale.US, at, a.lat, a.lon, "") + ","
                + (via == null ? "" : String.format(Locale.US, at, via.lat, via.lon, ",\"type\":\"through\",\"radius\":300") + ",")
                + String.format(Locale.US, at, b.lat, b.lon, "") + "],\"costing\":\"auto\",\"directions_type\":\"none\""
                + (via == null ? ",\"alternates\":2}" : "}");
        JSONObject r = new JSONObject(http("https://valhalla1.openstreetmap.de/route?json=" + URLEncoder.encode(ask, "UTF-8"), null, null, timeoutMs));
        JSONArray more = r.optJSONArray("alternates");
        List<Trip.Route> out = new ArrayList<>();
        for (int i = -1; i < (more == null ? 0 : more.length()); i++) {
            JSONObject t = i < 0 ? r.getJSONObject("trip") : more.getJSONObject(i).getJSONObject("trip"), sum = t.getJSONObject("summary");
            List<double[]> line = shape(t.getJSONArray("legs").getJSONObject(0).getString("shape"));
            if (line.size() < 2) continue;
            Trip.Route road = new Trip.Route((int) Math.round(sum.getDouble("time") / 60), sum.getDouble("length"), line);
            if (via != null) road.through = via.name;
            out.add(road);
        }
        return out;
    }

    /** Unpacks a route line: differences in steps of a millionth of a degree, five bits per character. */
    static List<double[]> shape(String s) {
        List<double[]> out = new ArrayList<>();
        int[] at = {0, 0};
        for (int i = 0, axis = 0; i < s.length(); axis = 1 - axis) {
            int bits, shift = 0, v = 0;
            do { bits = s.charAt(i++) - 63; v |= (bits & 31) << shift; shift += 5; } while (bits >= 32);
            at[axis] += (v & 1) != 0 ? ~(v >> 1) : v >> 1;
            if (axis == 1) out.add(new double[]{at[0] / 1e6, at[1] / 1e6});
        }
        return out;
    }

    private static long lastMapCall;

    /** The free map service allows one request a second. A passing failure gets one more try. */
    private static synchronized String map(String path) throws Exception {
        for (int attempt = 0; ; attempt++) {
            long wait = lastMapCall + 1100 * (attempt + 1) - System.currentTimeMillis();
            if (wait > 0) Thread.sleep(Math.min(wait, 2200));
            try { return http(MAP + path, null, null, 12000); }
            catch (IOException e) { if (attempt > 0) throw e; }
            finally { lastMapCall = System.currentTimeMillis(); }
        }
    }

    /** The areas and malls around these roads. */
    static List<Trip.Area> areas(List<Trip.Route> roads) throws Exception {
        double n = -90, s = 90, e = -180, w = 180;
        for (Trip.Route r : roads) for (double[] at : r.line) {
            n = Math.max(n, at[0]); s = Math.min(s, at[0]); e = Math.max(e, at[1]); w = Math.min(w, at[1]);
        }
        return areas(n + .008, s - .008, e + .008, w - .008, "place=suburb", "place=town", "place=village", "shop=mall");
    }

    private static List<Trip.Area> areas(double n, double s, double e, double w, String... kinds) throws Exception {
        List<Trip.Area> out = new ArrayList<>();
        for (String kind : kinds) {
            StringBuilder seen = new StringBuilder();
            for (int page = 0; page < 3; page++) { // 40 at a time
                JSONArray found = new JSONArray(map(String.format(Locale.US, "search?format=jsonv2&limit=40&bounded=1&accept-language=en"
                        + "&viewbox=%.3f,%.3f,%.3f,%.3f&q=%s", w, n, e, s, URLEncoder.encode("[" + kind + "]", "UTF-8"))
                        + (seen.length() == 0 ? "" : "&exclude_place_ids=" + seen)));
                for (int i = 0; i < found.length(); i++) {
                    JSONObject r = found.getJSONObject(i);
                    seen.append(seen.length() == 0 ? "" : ",").append(r.getLong("place_id"));
                    String name = r.optString("name");
                    if (!name.isEmpty() && !name.matches("(Ward|Zone) ?\\d.*"))
                        out.add(new Trip.Area(name, r.getDouble("lat"), r.getDouble("lon"), kind.startsWith("shop")));
                }
                if (found.length() < 40) break;
            }
        }
        return out;
    }

    private static final String MAP = "https://nominatim.openstreetmap.org/";

    /** Places with that name within about 50 km, nearest first: [{name, area, lat, lon}]. Never another city's. */
    static JSONArray places(String query, Prefs.Place near) throws Exception {
        JSONArray found = new JSONArray(map(String.format(Locale.US, "search?format=jsonv2&limit=8&bounded=1&accept-language=en"
                + "&viewbox=%.2f,%.2f,%.2f,%.2f&q=%s", near.lon - .5, near.lat + .5, near.lon + .5, near.lat - .5, URLEncoder.encode(query, "UTF-8"))));
        List<JSONObject> out = new ArrayList<>();
        double[] here = {near.lat, near.lon};
        for (int i = 0; i < found.length(); i++) {
            JSONObject r = found.getJSONObject(i);
            String full = r.getString("display_name"), name = r.optString("name");
            if (name.isEmpty()) name = full.split(",")[0];
            double lat = r.getDouble("lat"), lon = r.getDouble("lon"), km = Trip.km(here, new double[]{lat, lon});
            out.add(new JSONObject().put("name", name).put("area", String.format(Locale.US, "%.1f km, %s", km, full)).put("lat", lat).put("lon", lon).put("km", km));
        }
        out.sort(Comparator.comparingDouble(o -> o.optDouble("km")));
        return new JSONArray(out);
    }

    /** The nearest named area. The official address is no help in Chennai: it gives wards and zones instead. */
    static String areaName(double lat, double lon) throws Exception {
        String best = "";
        double nearest = 2.5;
        for (Trip.Area a : areas(lat + .025, lat - .025, lon + .025, lon - .025, "place=suburb", "place=village")) {
            double d = Trip.km(new double[]{lat, lon}, new double[]{a.lat, a.lon});
            if (d < nearest) { nearest = d; best = a.name; }
        }
        return !best.isEmpty() ? best : area(new JSONObject(map(String.format(Locale.US,
                "reverse?format=jsonv2&zoom=14&accept-language=en&lat=%.5f&lon=%.5f", lat, lon))));
    }

    /** An area name from an address, without Chennai's numbered wards and zones: a zone's name is often a far-off area. */
    static String area(JSONObject place) {
        JSONObject a = place.optJSONObject("address");
        if (a != null) for (String k : new String[]{"neighbourhood", "quarter", "village", "suburb", "town", "city_district", "city", "county"}) {
            String s = a.optString(k);
            if (!s.isEmpty() && !s.matches("(Ward|Zone) ?\\d.*")) return s;
        }
        return "";
    }

    static String gemini(String key, String prompt, int timeoutMs) throws Exception {
        String body = new JSONObject().put("contents", new JSONArray().put(new JSONObject()
                .put("role", "user").put("parts", new JSONArray().put(new JSONObject().put("text", prompt))))).toString();
        HttpError last = null;
        for (String model : MODELS) {
            try {
                return answer(http("https://generativelanguage.googleapis.com/v1beta/models/" + model
                        + ":generateContent", key, body, timeoutMs));
            } catch (HttpError e) {
                last = e;
                // Only a missing or busy model is worth another try; a bad key is not.
                if (e.code != 404 && e.code != 429 && e.code != 503) throw e;
            }
        }
        throw last;
    }

    static String answer(String json) throws Exception {
        JSONArray parts = new JSONObject(json).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length(); i++)
            if (!parts.getJSONObject(i).optBoolean("thought")) out.append(parts.getJSONObject(i).optString("text"));
        String text = out.toString().trim();
        if (text.isEmpty()) throw new IOException("Empty AI answer");
        return text;
    }

    private static String context(Forecast f, Trip t) {
        return "Place: " + f.place + ". Time now: " + Words.clock(f.now) + ". Hourly rain forecast for the rest of today:\n"
                + f.table() + (t == null ? "" : "Trip from " + t.home().at.name + " to " + t.work().at.name + " during travel hours:\n" + t)
                + "Decision already made by the app: " + (t == null ? Words.daily(f) : Words.trip(t)).title("en") + ".\n";
    }

    static String alertPrompt(Forecast f, Trip t, String language) {
        return context(f, t) + "Write a friendly alert for a person who chooses between bike and car, in "
                + ("en".equals(language) ? "simple English" : "simple spoken Tamil, in Tamil script")
                + ". At most 35 words, no markdown. Say which hours rain is expected and how to prepare. "
                + "Do not change the decision, and use only the numbers above.";
    }

    static String questionPrompt(Forecast f, Trip t, String before, String question) {
        return context(f, t) + "You are the Rain alert assistant, talking with a person who chooses between bike and car. "
                + "Your answer may be read aloud: at most 60 simple words, no markdown, no emoji, in the language of the "
                + "question. For weather use only the forecast above, and say so if it does not cover the question.\n"
                + (before.isEmpty() ? "" : "Conversation so far:\n" + before + "\n") + "Question: " + question;
    }
}
