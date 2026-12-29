package com.rainalert.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Today's remaining hours, and the rain decision. The decision is fixed rules, never the AI. */
final class Forecast {
    static final int RAIN_CHANCE = 40;
    static final int SMALL_CHANCE = 20;
    static final double RAIN_MM = 0.5;

    static final class Hour {
        final LocalDateTime start;
        final int chance;
        final double mm;

        Hour(LocalDateTime start, int chance, double mm) {
            this.start = start;
            this.chance = chance;
            this.mm = mm;
        }

        boolean rainy() { return chance >= RAIN_CHANCE || mm >= RAIN_MM; }

        String strength() {
            if (mm < 0.1) return "";
            return mm < 2.5 ? "light" : mm < 7.5 ? "moderate" : "heavy";
        }
    }

    final String place;
    final List<Hour> hours = new ArrayList<>();

    private Forecast(String place) { this.place = place; }

    /** Open-Meteo's rain values cover the hour ENDING at the given time, so each start is one hour earlier. */
    static Forecast parse(String json, String place, Instant nowUtc) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONObject h = root.getJSONObject("hourly");
        LocalDateTime now = LocalDateTime.ofInstant(nowUtc,
                ZoneOffset.ofTotalSeconds(root.getInt("utc_offset_seconds")));
        LocalDate today = now.toLocalDate();
        JSONArray t = h.getJSONArray("time"), p = h.getJSONArray("precipitation_probability"),
                m = h.getJSONArray("precipitation");
        Forecast f = new Forecast(place);
        for (int i = 0; i < t.length(); i++) {
            LocalDateTime end = LocalDateTime.parse(t.getString(i)), start = end.minusHours(1);
            if (!end.isAfter(now) || !start.toLocalDate().equals(today)) continue;
            if (p.isNull(i) && m.isNull(i)) continue;
            f.hours.add(new Hour(start, p.optInt(i, 0), m.optDouble(i, 0)));
        }
        if (f.hours.isEmpty()) throw new Exception("No forecast for today");
        return f;
    }

    static String clock(LocalDateTime t) {
        return t.format(DateTimeFormatter.ofPattern("h a", Locale.ENGLISH));
    }

    Hour firstRain() {
        for (Hour h : hours) if (h.rainy()) return h;
        return null;
    }

    private Hour likeliest() {
        Hour best = hours.get(0);
        for (Hour h : hours) if (h.chance > best.chance) best = h;
        return best;
    }

    boolean rain() { return firstRain() != null; }

    String title() {
        Hour first = firstRain();
        if (first == null) return "☀️ No rain expected. Take your bike";
        return first == hours.get(0) ? "🌧️ Rain expected now. Take your car"
                : "🌧️ Rain from about " + clock(first.start) + ". Take your car";
    }

    String advice() {
        if (rain()) return "Rainy hours in " + place + ": " + windows() + ". Prepare yourself: take the car, not the bike.";
        Hour top = likeliest();
        if (top.chance >= SMALL_CHANCE)
            return "Small chance (" + top.chance + "%) around " + clock(top.start) + " in " + place + ". Keep a raincoat.";
        return "Dry for the rest of today in " + place + ". Highest rain chance is " + top.chance + "%.";
    }

    /** Joins neighbouring rainy hours, e.g. "3 PM to 6 PM (up to 70%)". */
    String windows() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < hours.size(); i++) {
            if (!hours.get(i).rainy()) continue;
            int j = i, max = 0;
            while (j < hours.size() && hours.get(j).rainy()) max = Math.max(max, hours.get(j++).chance);
            if (out.length() > 0) out.append(", ");
            out.append(clock(hours.get(i).start)).append(" to ").append(clock(hours.get(j - 1).start.plusHours(1)))
                    .append(" (up to ").append(max).append("%)");
            i = j;
        }
        return out.toString();
    }

    String table() {
        StringBuilder out = new StringBuilder();
        for (Hour h : hours) {
            out.append(h.rainy() ? "🌧️ " : "▫️ ").append(clock(h.start)).append("   ").append(h.chance).append("%");
            if (h.mm >= 0.1) out.append(String.format(Locale.ENGLISH, "   %.1f mm %s", h.mm, h.strength()));
            out.append('\n');
        }
        return out.toString().trim();
    }
}
