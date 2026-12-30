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
import java.util.Locale;

/** All network calls. Weather: Open-Meteo, with MET Norway as backup (no key). AI: Gemini with the user's own key. */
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
            c.setRequestProperty("User-Agent", "RainAlertApp/3.0");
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

    private static String read(InputStream in) throws IOException {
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

    static Forecast forecast(Prefs.Place at, int timeoutMs) throws Exception {
        try {
            return Forecast.openMeteo(http(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.3f"
                    + "&longitude=%.3f&hourly=precipitation_probability,precipitation&minutely_15=precipitation"
                    + "&timezone=auto&forecast_days=2", at.lat, at.lon), null, null, timeoutMs), at.name, Instant.now());
        } catch (Exception first) { // Its daily limit is per internet address, which mobile networks share.
            try {
                return Forecast.metNorway(http(String.format(Locale.US, "https://api.met.no/weatherapi/locationforecast/2.0/"
                        + "compact?lat=%.3f&lon=%.3f", at.lat, at.lon), null, null, timeoutMs), at.name, Instant.now(),
                        ZoneId.systemDefault().getRules().getOffset(Instant.now()));
            } catch (Exception second) { throw first; }
        }
    }

    /** First match for a typed place name, or null. */
    static JSONObject findPlace(String name) throws Exception {
        JSONArray r = new JSONObject(http("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name="
                + URLEncoder.encode(name, "UTF-8"), null, null, 15000)).optJSONArray("results");
        return r == null || r.length() == 0 ? null : r.getJSONObject(0);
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

    private static String context(Forecast f) {
        return "Place: " + f.place + ". Time now: " + Words.clock(f.now) + ". Hourly rain forecast for the rest of today:\n"
                + f.table() + "Decision already made by the app: " + Words.daily(f).title("en") + ".\n";
    }

    static String alertPrompt(Forecast f, String language) {
        return context(f) + "Write a friendly alert for a person who chooses between bike and car, in "
                + ("en".equals(language) ? "simple English" : "simple spoken Tamil, in Tamil script")
                + ". At most 35 words, no markdown. Say which hours rain is expected and how to prepare. "
                + "Do not change the decision, and use only the numbers above.";
    }

    static String questionPrompt(Forecast f, String before, String question) {
        return context(f) + "You are the Rain alert assistant, talking with a person who chooses between bike and car. "
                + "Your answer may be read aloud: at most 60 simple words, no markdown, no emoji, in the language of the "
                + "question. For weather use only the forecast above, and say so if it does not cover the question.\n"
                + (before.isEmpty() ? "" : "Conversation so far:\n" + before + "\n") + "Question: " + question;
    }
}
