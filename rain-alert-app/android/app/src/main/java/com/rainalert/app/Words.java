package com.rainalert.app;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Alert text in Tamil and English. */
final class Words {
    private final String titleTa, titleEn, bodyTa, bodyEn;

    private Words(String titleTa, String titleEn, String bodyTa, String bodyEn) {
        this.titleTa = titleTa; this.titleEn = titleEn; this.bodyTa = bodyTa; this.bodyEn = bodyEn;
    }

    String title(String language) { return "en".equals(language) ? titleEn : titleTa; }
    String body(String language) {
        return "en".equals(language) ? bodyEn : "ta".equals(language) ? bodyTa : titleEn + ". " + bodyEn;
    }

    static String clock(LocalDateTime t) {
        return t.format(DateTimeFormatter.ofPattern(t.getMinute() == 0 ? "h a" : "h:mm a", Locale.ENGLISH));
    }

    static String clockTa(LocalDateTime t) {
        int h = t.getHour();
        String part = h < 4 || h >= 19 ? "இரவு" : h < 12 ? "காலை" : h < 16 ? "மதியம்" : "மாலை";
        return part + " " + t.format(DateTimeFormatter.ofPattern(t.getMinute() == 0 ? "h" : "h:mm", Locale.ENGLISH)) + " மணி";
    }

    private static String strength(double mm) {
        return mm >= Forecast.HEAVY_MM ? "Heavy rain" : mm >= Forecast.MEDIUM_MM ? "Medium rain" : "Light rain";
    }

    private static String strengthTa(double mm) {
        return mm >= Forecast.HEAVY_MM ? "பலத்த மழை" : mm >= Forecast.MEDIUM_MM ? "மிதமான மழை" : "லேசான மழை";
    }

    private static String chance(int c) { return c < 0 ? "" : " (" + c + "%)"; }

    /** Short lines under the big number on the home screen. */
    static String line(Forecast f) {
        Forecast.Rain r = f.rainToday();
        if (r != null) return strength(r.peak) + " until about " + clock(r.end) + ".";
        Forecast.Hour top = f.likeliest();
        return top.chance >= Forecast.SMALL_CHANCE ? top.chance + "% chance near " + clock(top.start) + ". Keep a raincoat." : "";
    }

    static String vehicle(Forecast f) { return f.rainToday() != null ? "Take your car." : "Take your bike."; }

    /** Car or bike for Home, the road and Work together. */
    static Words trip(Trip t) {
        Trip.Stop w = t.worst();
        String dayTa = t.tomorrow ? "நாளைக்கு " : "", dayEn = t.tomorrow ? "tomorrow " : "";
        String nearTa = w == t.home() ? "வீட்டு பக்கம்" : w == t.work() ? "ஆஃபீஸ் பக்கம்" : w.at.name.isEmpty() ? "வழியில" : w.at.name + " பக்கம்";
        String nearEn = w == t.home() ? "near home" : w == t.work() ? "near work" : w.at.name.isEmpty() ? "on the way" : "near " + w.at.name;
        String bodyTa = "வீடு: " + stateTa(t.home()) + "\nவழி: " + stateTa(t.worstBetween()) + "\nஆஃபீஸ்: " + stateTa(t.work());
        String bodyEn = "Home: " + stateEn(t.home()) + "\nOn the way: " + stateEn(t.worstBetween()) + "\nWork: " + stateEn(t.work());
        if (w.state == Trip.RAIN)
            return new Words("🌧️ " + dayTa + nearTa + " " + clockTa(w.when) + "க்கு மழை வரலாம். கார் எடுங்க",
                    "🌧️ Rain likely " + nearEn + " " + dayEn + "at about " + clock(w.when) + ". Take your car", bodyTa, bodyEn);
        if (t.car)
            return new Words("☁️ " + dayTa + nearTa + " மேகமா இருக்கும், மழை வரலாம். கார் எடுங்க",
                    "☁️ Cloudy " + nearEn + " " + dayEn + "and it may rain. Take your car", bodyTa, bodyEn);
        return new Words("☀️ " + dayTa + "வீடு, வழி, ஆஃபீஸ் எங்கும் மழை இல்ல. பைக் எடுங்க",
                "☀️ No rain " + dayEn + "at home, on the way or at work. Take your bike", bodyTa, bodyEn);
    }

    private static String stateTa(Trip.Stop s) {
        return s.state == Trip.CLEAR ? "மழை இல்ல" : (s.state == Trip.RAIN ? "மழை" + chance(s.chance) : "மேகம்") + ", " + clockTa(s.when) + " முதல்";
    }

    private static String stateEn(Trip.Stop s) {
        return s.state == Trip.CLEAR ? "dry" : (s.state == Trip.RAIN ? "rain" + chance(s.chance) : "cloudy") + " from " + clock(s.when);
    }

    String all() { return titleEn + ". " + bodyEn; }

    static Words daily(Forecast f) {
        Forecast.Rain r = f.rainToday();
        if (r == null) {
            Forecast.Hour top = f.likeliest();
            boolean small = top.chance >= Forecast.SMALL_CHANCE;
            return new Words("☀️ இன்னைக்கு மழை இல்ல. பைக் எடுங்க", "☀️ No rain today. Take your bike",
                    small ? clockTa(top.start) + "க்கு சின்ன வாய்ப்பு இருக்கு" + chance(top.chance) + ". ரெயின்கோட் வச்சுக்கோங்க."
                            : f.place + ": இன்னைக்கு முழுக்க மழை இருக்காது.",
                    small ? "Small chance" + chance(top.chance) + " near " + clock(top.start) + ". Keep a raincoat."
                            : f.place + " looks dry for the rest of today.");
        }
        boolean now = f.minutesTo(r) == 0;
        return new Words(now ? "🌧️ இப்பவே மழை இருக்கு. கார் எடுங்க" : "🌧️ " + clockTa(r.start) + "க்கு மழை வரும். கார் எடுங்க",
                now ? "🌧️ Rain expected now. Take your car" : "🌧️ Rain at about " + clock(r.start) + ". Take your car",
                f.place + ": " + strengthTa(r.peak) + chance(r.chance) + ", " + clockTa(r.end) + " வரை. பைக் வேண்டாம்.",
                f.place + ": " + strength(r.peak) + chance(r.chance) + " until about " + clock(r.end) + ". Leave the bike at home.");
    }

    static Words warning(Forecast f, Forecast.Rain r) {
        int m = f.minutesTo(r);
        return new Words("🌧️ " + m + " நிமிஷத்துல மழை வருது!", "🌧️ Rain in " + m + " minutes!",
                f.place + ": " + clockTa(r.start) + "க்கு " + strengthTa(r.peak) + chance(r.chance) + ", " + clockTa(r.end) + " வரை. குடை எடுங்க, இல்ல இப்பவே கிளம்புங்க.",
                f.place + ": " + strength(r.peak) + chance(r.chance) + " from " + clock(r.start) + " until about " + clock(r.end) + ". Take an umbrella or leave now.");
    }

    static Words offline() {
        return new Words("இன்டர்நெட் இல்ல, மழை தகவல் வரல", "Rain check is waiting for internet",
                "இன்டர்நெட் வந்ததும் தானா திரும்ப பார்க்கும்.", "It will check again when you are online.");
    }
}
