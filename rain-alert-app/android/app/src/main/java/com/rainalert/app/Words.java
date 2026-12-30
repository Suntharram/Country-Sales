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

    /** Short line under the big number on the home screen. */
    static String summary(Forecast f) {
        Forecast.Rain r = f.rainToday();
        if (r != null) return strength(r.peak) + " until about " + clock(r.end) + ". Take your car.";
        Forecast.Hour top = f.likeliest();
        return top.chance >= Forecast.SMALL_CHANCE
                ? "Take your bike, and keep a raincoat: " + top.chance + "% chance near " + clock(top.start) + "."
                : "Take your bike.";
    }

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
