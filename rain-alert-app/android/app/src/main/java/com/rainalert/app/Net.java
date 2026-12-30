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
import java.util.List;
import java.util.Locale;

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
            c.setRequestProperty("User-Agent", "RainAlertApp/4.0");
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

    /** One forecast per place, in the same order. */
    static List<Forecast> forecasts(List<Prefs.Place> places, int timeoutMs) throws Exception {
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
            try {
                for (Prefs.Place at : places)
                    out.add(Forecast.metNorway(http(String.format(Locale.US, "https://api.met.no/weatherapi/locationforecast/2.0/"
                            + "complete?lat=%.3f&lon=%.3f", at.lat, at.lon), null, null, timeoutMs), at.name, now,
                            ZoneId.systemDefault().getRules().getOffset(now)));
                return out;
            } catch (Exception second) { throw first; }
        }
    }

    /** The driving route as latitude, longitude pairs. */
    static List<double[]> road(Prefs.Place a, Prefs.Place b, int timeoutMs) throws Exception {
        JSONArray line = new JSONObject(http(String.format(Locale.US, "https://router.project-osrm.org/route/v1/driving/%.5f,%.5f;%.5f,%.5f"
                + "?overview=simplified&geometries=geojson", a.lon, a.lat, b.lon, b.lat), null, null, timeoutMs))
                .getJSONArray("routes").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates");
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < line.length(); i++) out.add(new double[]{line.getJSONArray(i).getDouble(1), line.getJSONArray(i).getDouble(0)});
        if (out.size() < 2) throw new IOException("No road");
        return out;
    }

    private static final String MAP = "https://nominatim.openstreetmap.org/";

    /** Places matching a typed name, best first: [{name, area, lat, lon}]. */
    static JSONArray places(String query) throws Exception { return places(query, null); }

    static JSONArray places(String query, Prefs.Place near) throws Exception {
        String q = URLEncoder.encode(query, "UTF-8");
        JSONArray out = new JSONArray(), found = new JSONArray();
        String box = near == null ? "" : String.format(Locale.US, "&viewbox=%.2f,%.2f,%.2f,%.2f",
                near.lon - .5, near.lat + .5, near.lon + .5, near.lat - .5);
        try { found = new JSONArray(http(MAP + "search?format=jsonv2&limit=6&accept-language=en" + box + "&q=" + q, null, null, 12000)); }
        catch (Exception e) { if (near == null) throw e; }
        for (int i = 0; i < found.length(); i++) {
            JSONObject r = found.getJSONObject(i);
            String full = r.getString("display_name"), name = r.optString("name");
            if (name.isEmpty()) name = full.split(",")[0];
            out.put(new JSONObject().put("name", name).put("area", full).put("lat", r.getDouble("lat")).put("lon", r.getDouble("lon")));
        }
        if (out.length() > 0) return out;
        found = new JSONObject(http("https://geocoding-api.open-meteo.com/v1/search?count=6&language=en&name=" + q, null, null, 12000)).optJSONArray("results");
        for (int i = 0; found != null && i < found.length(); i++) {
            JSONObject r = found.getJSONObject(i);
            out.put(new JSONObject().put("name", r.getString("name")).put("area", r.optString("admin1") + ", " + r.optString("country"))
                    .put("lat", r.getDouble("latitude")).put("lon", r.getDouble("longitude")));
        }
        return out;
    }

    static String areaName(double lat, double lon) throws Exception {
        return area(new JSONObject(http(String.format(Locale.US, MAP + "reverse?format=jsonv2&zoom=14&accept-language=en&lat=%.5f&lon=%.5f",
                lat, lon), null, null, 10000)));
    }

    /** The everyday area name; Chennai's map also has numbered wards and zones, which nobody uses. */
    static String area(JSONObject place) {
        JSONObject a = place.optJSONObject("address");
        if (a != null) for (String k : new String[]{"neighbourhood", "quarter", "village", "suburb", "town", "city_district", "city", "county"}) {
            String s = a.optString(k).replaceFirst("^Zone \\d+ ", "");
            if (!s.isEmpty() && !s.matches("(Ward|Zone) .*")) return s;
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
                + f.table() + (t == null ? "" : "Trip from Home to Work during travel hours:\n" + t)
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
