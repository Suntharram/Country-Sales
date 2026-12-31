package com.rainalert.app;

import android.net.Uri;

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
            NAME = Pattern.compile("(?:/maps/place/|[?&]q=)([^/&@]+)");

    static boolean isPlace(String link) { return link != null && link.contains("/maps/place/"); }

    /** The exact place only. */
    static double[] pin(String link) { return find(link, PIN); }

    /** The place, or else the middle of the map that the link shows. */
    static double[] position(String link) { return find(link, PIN, QUERY, VIEW); }

    private static double[] find(String link, Pattern... kinds) {
        String s = decode(link);
        for (Pattern p : kinds) {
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

    static String url(String text) {
        Matcher m = URL_IN_TEXT.matcher(text);
        return m.find() ? m.group() : null;
    }

    /** The place's own name: the first line of what Google Maps shares, if it is not the link. */
    static String title(String text) { return text.replaceAll("https?://\\S+", "").trim().split("\n")[0].trim(); }

    /** Null when the link does not say where it is; Google's own page then has to be opened. */
    static JSONObject resolve(String text, Prefs.Place near) throws Exception {
        String url = url(text), title = title(text), linkName = "";
        if (url == null) return title.isEmpty() ? null : Net.places(title, near).optJSONObject(0);
        double[] at = null;
        for (int hop = 0; hop < 6; hop++) {
            at = position(url);
            if (linkName.isEmpty()) linkName = name(url);
            if (at != null || !GooglePick.allowed(Uri.parse(url))) break;
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                String next = c.getResponseCode() / 100 == 3 ? c.getHeaderField("Location") : null;
                if (next == null) break;
                url = new URL(new URL(url), next).toString();
            } finally { c.disconnect(); }
        }
        return at == null ? null : new JSONObject().put("name", title.isEmpty() ? linkName : title).put("lat", at[0]).put("lon", at[1]);
    }
}
