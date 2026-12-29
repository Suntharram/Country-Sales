package com.rainalert.app;

import static org.junit.Assert.*;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.time.Instant;
import java.time.ZonedDateTime;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w400dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppTest {
    /** 48 hours from midnight 29 Dec in India; rain values are set by the time the hour ends. */
    static String json(int[][] rain) {
        StringBuilder t = new StringBuilder(), p = new StringBuilder(), m = new StringBuilder();
        for (int i = 0; i < 48; i++) {
            String c = i == 0 ? "" : ",";
            int chance = 5; double mm = 0;
            for (int[] r : rain) if (r[0] == i) { chance = r[1]; mm = r[2] / 10.0; }
            t.append(c).append(String.format("\"2026-12-%02dT%02d:00\"", 29 + i / 24, i % 24));
            p.append(c).append(chance); m.append(c).append(mm);
        }
        return "{\"utc_offset_seconds\":19800,\"hourly\":{\"time\":[" + t + "],\"precipitation_probability\":[" + p
                + "],\"precipitation\":[" + m + "]}}";
    }

    static final Instant EIGHT_AM = Instant.parse("2026-12-29T02:30:00Z");

    static Forecast at8(int[]... rain) throws Exception { return Forecast.parse(json(rain), "Chennai", EIGHT_AM); }

    @Test public void rainHourIsWhenItStarts() throws Exception {
        Forecast f = at8(new int[]{16, 70, 20}, new int[]{17, 45, 3}, new int[]{21, 10, 80});
        assertEquals("🌧️ Rain from about 3 PM. Take your car", f.title());
        assertEquals("3 PM to 5 PM (up to 70%), 8 PM to 9 PM (up to 10%)", f.windows());
    }

    @Test public void dryAndSmallChance() throws Exception {
        assertEquals("☀️ No rain expected. Take your bike", at8().title());
        assertTrue(at8(new int[]{18, 30, 0}).advice().contains("Small chance (30%) around 5 PM"));
    }

    @Test public void ignoresPastAndTomorrow() throws Exception {
        assertFalse(at8(new int[]{8, 90, 50}, new int[]{25, 90, 50}).rain());
        assertEquals(16, at8().hours.size()); // 8 AM to midnight
        assertTrue(at8(new int[]{24, 90, 50}).title().contains("11 PM"));
        assertTrue(at8(new int[]{9, 90, 50}).title().contains("expected now"));
    }

    @Test public void nextAlarm() {
        ZonedDateTime n = ZonedDateTime.parse("2026-12-31T07:59:00+05:30[Asia/Kolkata]");
        assertEquals("2026-12-31T08:00+05:30[Asia/Kolkata]", Alerts.next(n, 8, 0).toString());
        assertEquals("2027-01-01T08:00+05:30[Asia/Kolkata]", Alerts.next(n.plusMinutes(1), 8, 0).toString());
    }

    @Test public void geminiAnswerSkipsThoughts() throws Exception {
        assertEquals("Take the car", Net.answer("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"hm\",\"thought\":true},{\"text\":\"Take the car\"}]}}]}"));
    }

    @Test public void restartRestoresAlarm() {
        Context c = RuntimeEnvironment.getApplication();
        new AlarmReceiver().onReceive(c, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNotNull(org.robolectric.Shadows.shadowOf(c.getSystemService(AlarmManager.class)).peekNextScheduledAlarm());
    }

    @Test public void postsNotification() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Forecast f = at8(new int[]{16, 70, 20});
        Alerts.show(c, f.title(), f.advice());
        Notification n = org.robolectric.Shadows.shadowOf(c.getSystemService(NotificationManager.class)).getNotification(Alerts.ID);
        assertEquals(f.title(), n.extras.getString(Notification.EXTRA_TITLE));
        assertNotNull(n.contentIntent);
    }

    @Test public void screenOpens() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible().get();
        a.showForecast(at8(new int[]{16, 70, 20}, new int[]{17, 45, 3}));
        snap(a, "screen");
        snap(Robolectric.buildActivity(WelcomeActivity.class).create().start().resume().visible().get(), "welcome");
        android.graphics.drawable.Drawable icon = a.getDrawable(R.mipmap.ic_launcher);
        Bitmap b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, 400, 400); icon.draw(new Canvas(b)); png(b, "icon");
    }

    private static void snap(android.app.Activity a, String name) throws Exception {
        View v = ((ViewGroup) ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(0);
        v.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        v.layout(0, 0, 800, v.getMeasuredHeight());
        Bitmap b = Bitmap.createBitmap(800, v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        android.graphics.drawable.Drawable back = a.getDrawable(R.drawable.background);
        back.setBounds(0, 0, 800, v.getHeight()); back.draw(canvas); v.draw(canvas); png(b, name);
    }

    private static void png(Bitmap b, String name) throws Exception {
        new java.io.File("build").mkdirs();
        try (FileOutputStream o = new FileOutputStream("build/" + name + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
    }

    @Test public void savedKeyIsNeverShown() {
        new Prefs(RuntimeEnvironment.getApplication()).key("SECRET123");
        View w = Robolectric.buildActivity(WelcomeActivity.class).create().start().resume().visible().get().getWindow().getDecorView();
        View m = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible().get().getWindow().getDecorView();
        assertTrue(texts(w).contains("already saved and hidden"));
        assertTrue(texts(m).contains("AI is on"));
        assertFalse((texts(w) + texts(m)).contains("SECRET123"));
    }

    @Test public void firstOpenShowsSetupOnce() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().get();
        Intent i = org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(WelcomeActivity.class.getName(), i.getComponent().getClassName());
        WelcomeActivity w = Robolectric.buildActivity(WelcomeActivity.class).create().get();
        w.findViewById(R.id.skip).performClick();
        assertTrue(w.isFinishing());
        assertNull(org.robolectric.Shadows.shadowOf(Robolectric.buildActivity(MainActivity.class).create().get()).getNextStartedActivity());
    }

    @Test public void googleAccountOpensAiStudio() {
        WelcomeActivity w = Robolectric.buildActivity(WelcomeActivity.class).create().get();
        w.findViewById(R.id.google).performClick();
        org.robolectric.shadows.ShadowActivity sh = org.robolectric.Shadows.shadowOf(w);
        w.onActivityResult(sh.getNextStartedActivityForResult().requestCode, android.app.Activity.RESULT_OK,
                new Intent().putExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME, "a+b@example.com"));
        android.net.Uri u = sh.getNextStartedActivity().getData();
        assertEquals("a+b@example.com", u.getQueryParameter("Email"));
        assertEquals("https://aistudio.google.com/apikey", u.getQueryParameter("continue"));
    }

    @Test public void onlyKeyLikeTextIsAccepted() {
        assertTrue(WelcomeActivity.looksLikeKey("AIzaSyA-1234567890_abcdefghij"));
        assertFalse(WelcomeActivity.looksLikeKey("some other text I copied earlier today"));
    }

    @Test public void micOpensVoiceInput() {
        new Prefs(RuntimeEnvironment.getApplication()).key("SECRET123");
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().get();
        a.findViewById(R.id.speak).performClick();
        assertEquals(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH,
                org.robolectric.Shadows.shadowOf(a).getNextStartedActivityForResult().intent.getAction());
    }

    private static String texts(View v) {
        StringBuilder s = new StringBuilder();
        if (v instanceof android.widget.TextView) s.append(((android.widget.TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) s.append(texts(((ViewGroup) v).getChildAt(i)));
        return s.toString();
    }
}
