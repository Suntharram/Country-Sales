package com.rainalert.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class RainTest {
    static final Instant EIGHT_AM = Instant.parse("2026-12-29T02:30:00Z"); // India
    private Context c;
    private Prefs p;

    @Before public void setUp() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true); // real phones grant this at install
        c = RuntimeEnvironment.getApplication(); p = new Prefs(c); }

    /** 48 hours from midnight in India. Each rain is {hour it ENDS, chance, tenths of mm}. */
    static Forecast at(Instant now, String slots, int[]... rain) throws Exception {
        StringBuilder t = new StringBuilder(), ch = new StringBuilder(), m = new StringBuilder();
        for (int i = 0; i < 48; i++) {
            int chance = 5; double mm = 0;
            for (int[] r : rain) if (r[0] == i) { chance = r[1]; mm = r[2] / 10.0; }
            String s = i == 0 ? "" : ",";
            t.append(s).append(String.format("\"2026-12-%02dT%02d:00\"", 29 + i / 24, i % 24));
            ch.append(s).append(chance); m.append(s).append(mm);
        }
        return Forecast.openMeteo(new org.json.JSONObject("{\"utc_offset_seconds\":19800,\"hourly\":{\"time\":[" + t + "],\"precipitation_probability\":["
                + ch + "],\"precipitation\":[" + m + "]}" + slots + "}"), "Town", now);
    }

    static Forecast at8(int[]... rain) throws Exception { return at(EIGHT_AM, "", rain); }

    @Test public void rainHourIsWhenItStarts() throws Exception {
        Forecast f = at8(new int[]{16, 70, 30}, new int[]{17, 45, 3});
        assertEquals("🌧️ Rain at about 3 PM. Take your car", Words.daily(f).title("en"));
        assertEquals("🌧️ மதியம் 3 மணிக்கு மழை வரும். கார் எடுங்க", Words.daily(f).title("ta"));
        assertEquals("Medium rain until about 5 PM.", Words.line(f));
        assertEquals("Take your car.", Words.vehicle(f));
        assertEquals(420, f.minutesTo(f.rainToday()));
        assertEquals(12, f.json("ta").getJSONArray("next").length());
    }

    @Test public void quarterHoursNarrowTheStart() throws Exception {
        String q = ",\"minutely_15\":{\"time\":[\"2026-12-29T15:15\",\"2026-12-29T15:30\",\"2026-12-29T15:45\"],\"precipitation\":[0,0,1.2]}";
        assertEquals("3:30 PM", Words.clock(at(EIGHT_AM, q, new int[]{16, 70, 30}).rainToday().start));
    }

    @Test public void dryDaysIgnorePastAndTomorrow() throws Exception {
        Forecast f = at8(new int[]{8, 90, 50}, new int[]{26, 90, 50});
        assertNull(f.rainToday());
        assertEquals("☀️ No rain today. Take your bike", Words.daily(f).title("en"));
        assertEquals("1 AM", Words.clock(f.next("Light").start)); // tomorrow still gets its own warning
        assertTrue(Words.line(at8(new int[]{18, 30, 0})).contains("30% chance near 5 PM"));
        assertTrue(Words.daily(at8(new int[]{9, 90, 50})).title("en").contains("now"));
    }

    @Test public void strengthSetting() throws Exception {
        Forecast f = at8(new int[]{12, 60, 6}, new int[]{16, 70, 30}, new int[]{20, 80, 90});
        assertEquals("11 AM", Words.clock(f.next("Light").start));
        assertEquals("3 PM", Words.clock(f.next("Medium").start));
        assertEquals("7 PM", Words.clock(f.next("Heavy").start));
    }

    @Test public void backupSource() throws Exception {
        String json = "{\"properties\":{\"timeseries\":[{\"time\":\"2026-12-29T02:00:00Z\",\"data\":{\"next_1_hours\":{\"details\":{\"precipitation_amount\":0}}}},"
                + "{\"time\":\"2026-12-29T09:30:00Z\",\"data\":{\"next_1_hours\":{\"details\":{\"precipitation_amount\":3.1}}}},"
                + "{\"time\":\"2026-12-31T00:00:00Z\",\"data\":{}}]}}";
        Forecast f = Forecast.metNorway(json, "Town", EIGHT_AM, ZoneOffset.ofHoursMinutes(5, 30));
        assertEquals("🌧️ Rain at about 3 PM. Take your car", Words.daily(f).title("en"));
        assertFalse(Words.daily(f).body("en").contains("%"));
    }

    @Test public void warnsOncePerRain() throws Exception {
        Forecast early = at8(new int[]{16, 70, 30});
        List<String> aloud = new ArrayList<>();
        long rain = early.epoch(LocalDateTime.parse("2026-12-29T15:00"));
        assertEquals(rain - 30 * 60_000L, Alerts.warn(c, p, "here", early, aloud)); // plans 2:30 PM
        assertNull(notification(Alerts.ID_WARNING));

        Forecast close = at(Instant.parse("2026-12-29T09:05:00Z"), "", new int[]{16, 70, 30}); // 2:35 PM
        Alerts.warn(c, p, "here", close, aloud);
        Notification n = notification(Alerts.ID_WARNING);
        assertEquals("🌧️ 25 நிமிஷத்துல மழை வருது!", n.extras.getString(Notification.EXTRA_TITLE));
        assertNotNull(n.contentIntent);
        assertTrue(p.p.getString("last_alert", "").contains("25"));

        c.getSystemService(NotificationManager.class).cancelAll();
        assertEquals(Long.MAX_VALUE, Alerts.warn(c, p, "here", close, aloud));
        assertNull(notification(Alerts.ID_WARNING));
    }

    private Notification notification(int id) {
        return shadowOf(c.getSystemService(NotificationManager.class)).getNotification(id);
    }

    @Test public void missedDailyAlertIsStillDue() {
        ZonedDateTime day = ZonedDateTime.parse("2026-12-29T08:00:00+05:30[Asia/Kolkata]");
        assertFalse(Alerts.dailyDue(p, day.minusMinutes(1)));
        assertTrue(Alerts.dailyDue(p, day));
        assertTrue(Alerts.dailyDue(p, day.plusHours(2)));
        assertFalse(Alerts.dailyDue(p, day.plusHours(5)));
        Alerts.markDaily(p, day);
        assertFalse(Alerts.dailyDue(p, day.plusMinutes(1)));
        assertTrue(Alerts.dailyDue(p, day.plusDays(1)));
    }

    @Test public void alarmAndBackupAreSet() {
        new AlarmReceiver().onReceive(c, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNotNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
        assertNotNull(c.getSystemService(JobScheduler.class).getPendingJob(3));
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService());
    }

    @Test public void alarmStartsTheCheck() {
        new AlarmReceiver().onReceive(c, new Intent(Alerts.DAILY));
        Intent i = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
        assertEquals(AlertService.class.getName(), i.getComponent().getClassName());
        assertEquals(Alerts.DAILY, i.getAction());
    }

    // ---- Home, the road and Work

    static Forecast sky(int hour, int chance, double mm, int cloud) throws Exception {
        Forecast f = at8();
        f.all.replaceAll(h -> h.start.toString().equals(String.format("2026-12-29T%02d:00", hour)) ? new Forecast.Hour(h.start, chance, mm, cloud) : h);
        return f;
    }

    static Trip trip(boolean cloudyMeansCar, Forecast... f) {
        List<Trip.Stop> stops = new ArrayList<>();
        String[] names = {"Area A", "Middle", "Area B"};
        for (int i = 0; i < 3; i++) stops.add(new Trip.Stop(new Prefs.Place("x", names[i], 13, 80), i * 5));
        return new Trip(stops, List.of(f), 8, 21, cloudyMeansCar);
    }

    @Test public void bikeOnlyWhenAllThreeAreDry() throws Exception {
        assertEquals("☀️ No rain on your whole trip. Take your bike", Words.trip(trip(true, at8(), at8(), at8())).title("en"));
        Forecast wet = sky(15, 60, 1, 90);
        for (int i = 0; i < 3; i++) {
            Forecast[] f = {at8(), at8(), at8()};
            f[i] = wet;
            assertTrue(trip(false, f).car);
        }
        assertEquals("🌧️ Rain likely near Middle at about 3 PM. Take your car", Words.trip(trip(true, at8(), wet, at8())).title("en"));
        assertEquals("🌧️ Middle பக்கம் மதியம் 3 மணிக்கு மழை வரலாம். கார் எடுங்க", Words.trip(trip(true, at8(), wet, at8())).title("ta"));
        assertTrue(trip(true, at8(), sky(15, 20, .1, 0), at8()).car); // light drops
    }

    @Test public void thickCloudMeansCarUnlessSwitchedOff() throws Exception {
        Forecast cloudy = sky(10, 10, 0, 85);
        assertTrue(trip(true, at8(), at8(), cloudy).car);
        assertFalse(trip(false, at8(), at8(), cloudy).car);
        assertFalse(trip(true, at8(), at8(), sky(10, 10, 0, 50)).car);
        assertFalse(trip(true, at8(), at8(), sky(22, 90, 5, 90)).car); // after travel hours
        assertFalse(trip(true, at8(), at8(), sky(7, 90, 5, 90)).car); // already past
    }

    @Test public void changesToCarAreToldOnce() throws Exception {
        ZonedDateTime day = ZonedDateTime.parse("2026-12-29T11:00:00+05:30[Asia/Kolkata]");
        Trip wet = trip(true, at8(), sky(15, 60, 1, 90), at8());
        List<String> aloud = new ArrayList<>();
        Alerts.changed(c, p, wet, day, aloud);
        assertTrue(aloud.isEmpty()); // no morning alert yet
        Alerts.markDaily(p, day);
        p.p.edit().putBoolean("said_car", false).apply();
        Alerts.changed(c, p, wet, day, aloud);
        Alerts.changed(c, p, wet, day, aloud);
        assertEquals(1, aloud.size());
        assertNotNull(notification(Alerts.ID_DAILY));
    }

    static String names(List<Trip.Stop> stops) {
        StringBuilder out = new StringBuilder();
        for (Trip.Stop s : stops) out.append(s.at.name.isEmpty() ? "-" : s.at.name).append(' ');
        return out.toString().trim();
    }

    @Test public void onlyAreasOnTheRoadAreShown() {
        List<double[]> line = List.of(new double[]{13, 80}, new double[]{13, 80.05}, new double[]{13, 80.1}); // 10.8 km east
        List<Trip.Area> areas = List.of(new Trip.Area("Second", 13.003, 80.06, false), new Trip.Area("First", 12.998, 80.03, false),
                new Trip.Area("Twin", 12.994, 80.031, false), new Trip.Area("Faraway", 13.02, 80.05, false), new Trip.Area("Mall", 13.001, 80.045, true),
                new Trip.Area("BesideHome", 13, 80.002, false));
        List<Trip.Stop> s = Trip.stops(line, areas);
        assertEquals("- First, Twin Mall Second -", names(s));
        assertEquals(3.2, s.get(1).km, .1);
        assertEquals("- - - -", names(Trip.stops(line, List.of()))); // still checks the sky between
        assertEquals(3, Trip.stops(List.of(line.get(0), line.get(0)), List.of()).size()); // Home and Work in one place
    }

    @Test public void roadsAreToldApart() {
        List<double[]> line = List.of(new double[]{13, 80}, new double[]{13, 80.1});
        List<Trip.Route> roads = List.of(new Trip.Route(30, 10.8, line), new Trip.Route(35, 10.8, line));
        Trip.Area both = new Trip.Area("Both", 13, 80.05, false);
        roads.get(0).stops = Trip.stops(line, List.of(both, new Trip.Area("North", 13, 80.03, false)));
        roads.get(1).stops = Trip.stops(line, List.of(both, new Trip.Area("South", 13, 80.07, false)));
        assertEquals("North", Trip.via(roads, 0));
        assertEquals("South", Trip.via(roads, 1));
    }

    @Test public void atMostFiveAreasSpreadOut() {
        List<double[]> line = List.of(new double[]{13, 80}, new double[]{13, 80.1});
        List<Trip.Area> areas = new ArrayList<>();
        for (int i = 1; i <= 9; i++) areas.add(new Trip.Area("A" + i, 13, 80 + i / 100.0, false));
        List<Trip.Stop> s = Trip.stops(line, areas);
        assertEquals(7, s.size());
        for (int i = 1; i < s.size(); i++) assertTrue(s.get(i).km - s.get(i - 1).km < 3.5);
    }

    @Test public void tappedGooglePlaceComesBack() {
        Intent open = new Intent(c, GooglePick.class).setData(GooglePick.search("", p.place(Prefs.HERE)));
        GooglePick a = org.robolectric.Robolectric.buildActivity(GooglePick.class, open).create().get();
        assertEquals("https://www.google.com/maps/@13.0827,80.2707,15z?hl=en", shadowOf(a.web).getLastLoadedUrl());
        android.webkit.WebViewClient page = shadowOf(a.web).getWebViewClient();
        page.doUpdateVisitedHistory(a.web, "https://www.google.com/maps/search/test", false);
        assertFalse(a.isFinishing());
        assertFalse(MapLink.isPlace("https://www.google.com/maps/@12.9,80.2,15z")); // only the map: must not be saved as a place
        assertFalse(MapLink.isPlace(null));
        page.doUpdateVisitedHistory(a.web, "https://www.google.com/maps/place/Test+Office/@12.9,80.2,17z/data=!4m6!3m5!1s0x1:0x2!8m2!3d12.98!4d80.25", false);
        assertTrue(a.isFinishing());
        Intent back = shadowOf(a).getResultIntent();
        assertFalse(back.getBooleanExtra("unsure", true));
        assertEquals("Test Office", back.getStringExtra("name"));
        assertEquals(12.98, back.getDoubleExtra("lat", 0), 1e-9);
    }

    @Test public void routeLineIsUnpacked() {
        List<double[]> line = Net.shape("_izlhA~rlgdF_{geC~ywl@"); // the format's published example
        assertArrayEquals(new double[]{38.5, -120.2}, line.get(0), 1e-6);
        assertArrayEquals(new double[]{40.7, -120.95}, line.get(1), 1e-6);
    }

    @Test public void googlePageStaysOnGoogle() {
        assertTrue(GooglePick.allowed(android.net.Uri.parse("https://maps.app.goo.gl/abc")));
        assertTrue(GooglePick.allowed(GooglePick.search("Test Office", p.place(Prefs.HERE))));
        assertFalse(GooglePick.allowed(android.net.Uri.parse("https://google.com.example.org/maps")));
        assertFalse(GooglePick.allowed(android.net.Uri.parse("http://www.google.com/maps")));
        assertNull(MapLink.pin("https://www.google.com/maps/place/Test/@12.9,80.2,17z"));
        assertEquals("Test Office", MapLink.title("Test Office\nMain Road\nhttps://maps.app.goo.gl/abc"));
    }

    @Test public void googleMapsLinks() throws Exception {
        assertArrayEquals(new double[]{12.98, 80.25}, MapLink.position("https://www.google.com/maps/place/Test+Office/@12.9,80.2,17z/data=!3d12.98!4d80.25"), 1e-9);
        assertArrayEquals(new double[]{12.9, 80.2}, MapLink.position("https://www.google.com/maps/@12.9,80.2,17z"), 1e-9);
        assertArrayEquals(new double[]{12.9, 80.2}, MapLink.position("https://maps.google.com/?q=12.9,80.2"), 1e-9);
        assertNull(MapLink.position("https://maps.app.goo.gl/abc"));
        assertEquals("Test Office", MapLink.name("https://www.google.com/maps/place/Test+Office/@12.9,80.2,17z"));
        assertEquals("Test Office", MapLink.resolve("Test Office\nhttps://www.google.com/maps/@12.9,80.2,17z", p.place(Prefs.HERE)).getString("name"));
        assertEquals("Chennai", Net.area(new org.json.JSONObject("{\"address\":{\"neighbourhood\":\"Ward 174\",\"suburb\":\"Zone 13 Adyar\",\"city\":\"Chennai\"}}")));
    }

    @Test public void fromAndToCanBeSwappedAndNearbyPlacesWarnOnce() throws Exception {
        p.place(Prefs.HERE, "Here", 12.94, 80.24);
        p.place(Prefs.HOME, "Start", 12.941, 80.241);
        p.swap(); // no destination yet
        assertEquals("Start", p.place(Prefs.HOME).name);
        p.place(Prefs.WORK, "End", 12.92, 80.13);
        assertEquals(2, p.watched().size());
        p.p.edit().putInt("route", 2).commit();
        p.swap();
        assertEquals("End", p.place(Prefs.HOME).name);
        assertEquals(80.241, p.place(Prefs.WORK).lon, 1e-9);
        assertEquals(0, p.route());
        for (int i = 0; i < 9; i++) p.remember("Place " + i % 7, 13, 80);
        assertEquals(6, p.recent().length());
        assertEquals("Place 1", p.recent().getJSONObject(0).getString("name"));
    }

    @Test public void smallRules() {
        assertTrue(Alerts.isNight(LocalTime.of(23, 0)) && Alerts.isNight(LocalTime.of(5, 59)));
        assertFalse(Alerts.isNight(LocalTime.of(6, 0)) || Alerts.isNight(LocalTime.of(22, 59)));
        assertTrue(MainActivity.looksLikeKey("AIzaSyA-1234567890_abcdefghij"));
        assertFalse(MainActivity.looksLikeKey("some other text I copied earlier"));
        assertEquals("a+b@example.com", MainActivity.studio("a+b@example.com").getQueryParameter("Email"));
        assertEquals("Chennai", p.place(Prefs.HERE).name);
        assertNull(p.place(Prefs.HOME));
    }
}
