package com.rainalert.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Hourly and 15-minute rain for one place, and the rain decision. The decision is fixed rules, never the AI. */
final class Forecast {
    static final int RAIN_CHANCE = 40, SMALL_CHANCE = 20, UNKNOWN = -1;
    static final double RAIN_MM = 0.5, MEDIUM_MM = 2.5, HEAVY_MM = 7.5;

    static final class Hour {
        final LocalDateTime start;
        final int chance; // percent, or UNKNOWN from the backup source
        final double mm;
        final int cloud; // percent of sky under low and middle cloud, the kind that brings rain

        Hour(LocalDateTime start, int chance, double mm, int cloud) {
            this.start = start; this.chance = chance; this.mm = mm; this.cloud = cloud;
        }

        boolean rainy() { return chance >= RAIN_CHANCE || mm >= RAIN_MM; }

        boolean reaches(String level) {
            return "Heavy".equals(level) ? mm >= HEAVY_MM : "Medium".equals(level) ? mm >= MEDIUM_MM : rainy();
        }
    }

    static final class Slot {
        final LocalDateTime start;
        final double mm;
        Slot(LocalDateTime start, double mm) { this.start = start; this.mm = mm; }
    }

    /** One continuous spell of rain. */
    static final class Rain {
        final LocalDateTime start, end;
        final double peak;
        final int chance;
        Rain(LocalDateTime start, LocalDateTime end, double peak, int chance) {
            this.start = start; this.end = end; this.peak = peak; this.chance = chance;
        }
    }

    final String place;
    final LocalDateTime now;
    final ZoneOffset offset;
    /** Everything known from now on, tomorrow included. */
    final List<Hour> all = new ArrayList<>();
    final List<Slot> slots = new ArrayList<>();

    private Forecast(String place, Instant now, ZoneOffset offset) {
        this.place = place;
        this.offset = offset;
        this.now = LocalDateTime.ofInstant(now, offset);
    }

    /** Open-Meteo's rain values cover the period ENDING at the given time, so each start is one step earlier. */
    static Forecast openMeteo(JSONObject root, String place, Instant now) throws JSONException {
        JSONObject h = root.getJSONObject("hourly");
        Forecast f = new Forecast(place, now, ZoneOffset.ofTotalSeconds(root.getInt("utc_offset_seconds")));
        JSONArray t = h.getJSONArray("time"), p = h.getJSONArray("precipitation_probability"), m = h.getJSONArray("precipitation"),
                low = h.optJSONArray("cloud_cover_low"), mid = h.optJSONArray("cloud_cover_mid");
        for (int i = 0; i < t.length(); i++) {
            LocalDateTime end = LocalDateTime.parse(t.getString(i));
            if (!end.isAfter(f.now) || p.isNull(i) && m.isNull(i)) continue;
            f.all.add(new Hour(end.minusHours(1), p.optInt(i, UNKNOWN), m.optDouble(i, 0),
                    low == null || mid == null ? 0 : Math.max(low.optInt(i, 0), mid.optInt(i, 0))));
        }
        JSONObject q = root.optJSONObject("minutely_15");
        if (q != null) for (int i = 0; i < q.getJSONArray("time").length(); i++) {
            LocalDateTime end = LocalDateTime.parse(q.getJSONArray("time").getString(i));
            if (end.isAfter(f.now)) f.slots.add(new Slot(end.minusMinutes(15), q.getJSONArray("precipitation").optDouble(i, 0)));
        }
        return f.ready();
    }

    /** Backup source. Its values cover the hour that STARTS at the given time; it gives no chance for India. */
    static Forecast metNorway(String json, String place, Instant now, ZoneOffset offset) throws JSONException {
        Forecast f = new Forecast(place, now, offset);
        JSONArray t = new JSONObject(json).getJSONObject("properties").getJSONArray("timeseries");
        for (int i = 0; i < t.length(); i++) {
            JSONObject next = t.getJSONObject(i).getJSONObject("data").optJSONObject("next_1_hours");
            LocalDateTime start = OffsetDateTime.parse(t.getJSONObject(i).getString("time"))
                    .withOffsetSameInstant(offset).toLocalDateTime();
            if (next == null || !start.plusHours(1).isAfter(f.now)) continue;
            JSONObject sky = t.getJSONObject(i).getJSONObject("data").optJSONObject("instant");
            if (sky != null) sky = sky.getJSONObject("details");
            f.all.add(new Hour(start, UNKNOWN, next.getJSONObject("details").optDouble("precipitation_amount", 0), sky == null ? 0
                    : (int) Math.max(sky.optDouble("cloud_area_fraction_low", 0), sky.optDouble("cloud_area_fraction_medium", 0))));
        }
        return f.ready();
    }

    private Forecast ready() throws JSONException {
        if (all.isEmpty()) throw new JSONException("No forecast for now");
        if (slots.isEmpty()) for (Hour h : all) for (int i = 0; i < 4; i++) {
            LocalDateTime s = h.start.plusMinutes(15 * i);
            if (s.plusMinutes(15).isAfter(now)) slots.add(new Slot(s, h.mm / 4));
        }
        return this;
    }

    List<Hour> today() {
        List<Hour> out = new ArrayList<>();
        for (Hour h : all) if (!h.start.toLocalDate().isAfter(now.toLocalDate())) out.add(h);
        return out;
    }

    /** The first spell that reaches the wanted strength, or null. */
    static Rain first(List<Hour> hours, List<Slot> slots, String level) {
        for (int i = 0; i < hours.size(); i++) {
            Hour h = hours.get(i);
            if (!h.reaches(level)) continue;
            double peak = 0;
            int chance = UNKNOWN, j = i;
            for (; j < hours.size() && hours.get(j).rainy(); j++) {
                peak = Math.max(peak, hours.get(j).mm);
                chance = Math.max(chance, hours.get(j).chance);
            }
            LocalDateTime start = h.start;
            for (Slot s : slots) // 15-minute data can narrow down the start inside that hour
                if (s.mm >= 0.1 && !s.start.isBefore(h.start) && s.start.isBefore(h.start.plusHours(1))) { start = s.start; break; }
            return new Rain(start, hours.get(j - 1).start.plusHours(1), peak, chance);
        }
        return null;
    }

    Rain rainToday() { return first(today(), slots, "Light"); }
    Rain next(String level) { return first(all, slots, level); }

    int minutesTo(Rain r) { return (int) Math.max(0, Duration.between(now, r.start).toMinutes()); }
    long epoch(LocalDateTime t) { return t.toInstant(offset).toEpochMilli(); }

    Hour likeliest() {
        Hour best = today().get(0);
        for (Hour h : today()) if (h.chance > best.chance) best = h;
        return best;
    }

    /** Plain text for the AI. */
    String table() {
        StringBuilder out = new StringBuilder();
        for (Hour h : today()) out.append(Words.clock(h.start)).append(": ")
                .append(h.chance == UNKNOWN ? "" : h.chance + "% chance, ")
                .append(String.format(Locale.ENGLISH, "%.1f mm\n", h.mm));
        return out.toString();
    }

    JSONObject json(String language) throws JSONException {
        Rain r = rainToday();
        JSONArray hours = new JSONArray(), next = new JSONArray();
        for (Hour h : today()) hours.put(new JSONObject().put("time", Words.clock(h.start)).put("chance", h.chance)
                .put("mm", h.mm).put("rainy", h.rainy()));
        for (Slot s : slots) if (next.length() < 12) next.put(new JSONObject().put("time", Words.clock(s.start)).put("mm", s.mm));
        Words w = Words.daily(this);
        return new JSONObject().put("place", place).put("rain", r != null).put("minutes", r == null ? -1 : minutesTo(r))
                .put("start", r == null ? "" : Words.clock(r.start)).put("line", Words.line(this))
                .put("vehicle", Words.vehicle(this))
                .put("title", w.title(language)).put("body", w.body(language)).put("hours", hours).put("next", next);
    }
}
