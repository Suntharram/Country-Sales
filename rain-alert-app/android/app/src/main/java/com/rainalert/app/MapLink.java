package com.rainalert.app;

import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a place shared from Google Maps into a name and a position. */
final class MapLink {
    private static final String N = "(-?\\d{1,3}\\.\\d+)";
    private static final Pattern URL_IN_TEXT = Pattern.compile("https?://\\S+"),
            PIN = Pattern.compile("!3d" + N + "!4d" + N),
            QUERY = Pattern.compile("(?:[?&](?:q|ll|query|center|destination)=|/search/|/place/|geo:)(?:loc:)?" + N + ",[+ ]*" + N),
            VIEW = Pattern.compile("@" + N + "," + N),
            PREVIEW = Pattern.compile("center=" + N + "(?:%2C|,)" + N),
            NAME = Pattern.compile("(?:/maps/place/|[?&]q=)([^/&@]+)");

    static double[] position(String link) {
        String s = decode(link);
        for (Pattern p : new Pattern[]{PIN, QUERY, VIEW}) {
            Matcher m = p.matcher(s);
            if (m.find()) return new double[]{Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))};
        }
        return null;
    }

    static String name(String link) {
        Matcher m = NAME.matcher(link);
        return m.find() ? decode(m.group(1)).trim() : "";
    }

    private static String decode(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private static boolean google(URL u) {
        String h = u.getHost();
        return "https".equals(u.getProtocol()) && (h.equals("goo.gl") || h.endsWith(".goo.gl") || h.matches("(.+\\.)?google\\.(com|co\\.in)"));
    }

    /** Null when nothing was found. The person always confirms the pin on the map. */
    static JSONObject resolve(String text) throws Exception {
        Matcher link = URL_IN_TEXT.matcher(text);
        String title = text.replaceAll("https?://\\S+", "").trim();
        if (!link.find()) return title.isEmpty() ? null : first(title);
        String url = link.group(), linkName = "";
        double[] at = null;
        for (int hop = 0; hop < 6 && at == null; hop++) {
            at = position(url);
            if (linkName.isEmpty()) linkName = name(url);
            URL u = new URL(url);
            if (at != null || !google(u)) break;
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                String next = c.getResponseCode() / 100 == 3 ? c.getHeaderField("Location") : null;
                if (next == null) {
                    if (c.getResponseCode() == 200) {
                        Matcher m = PREVIEW.matcher(Net.read(c.getInputStream()));
                        if (m.find()) at = new double[]{Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))};
                    }
                    break;
                }
                url = new URL(u, next).toString();
            } finally { c.disconnect(); }
        }
        String name = !title.isEmpty() ? title.split("\n")[0].trim() : linkName;
        if (at == null) {
            JSONObject found = linkName.isEmpty() ? null : first(linkName);
            return found != null || name.isEmpty() ? found : first(name);
        }
        return new JSONObject().put("name", name).put("lat", at[0]).put("lon", at[1]);
    }

    private static JSONObject first(String query) throws Exception { return Net.places(query).optJSONObject(0); }
}
