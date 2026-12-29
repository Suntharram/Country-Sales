package com.rainalert.app;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int ASK_NOTIFY = 1, ASK_LOCATION = 2, SPEAK = 3;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Prefs prefs;
    private volatile Forecast forecast;
    private final List<String> talk = new ArrayList<>();
    private TextToSpeech voice;
    private boolean voiceReady, askedNotify;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        prefs = new Prefs(this);
        Alerts.schedule(this);
        voice = new TextToSpeech(this, status -> voiceReady = status == TextToSpeech.SUCCESS);
        if (!prefs.isWelcomed() && state == null) startActivity(new Intent(this, WelcomeActivity.class));

        click(R.id.refresh, this::refresh);
        click(R.id.time, () -> new TimePickerDialog(this, (v, h, m) -> {
            prefs.time(h, m);
            Alerts.schedule(this);
            labels();
        }, prefs.hour(), prefs.minute(), false).show());
        click(R.id.save_place, this::searchPlace);
        click(R.id.gps, this::useLocation);
        click(R.id.ai_setup, () -> startActivity(new Intent(this, WelcomeActivity.class)));
        click(R.id.speak, this::listen);
        click(R.id.ask, this::askTyped);
        click(R.id.test, () -> io.execute(() -> {
            if (!Alerts.check(getApplicationContext(), 15000, 20000)) toast("Could not load the forecast. Check your internet.");
        }));
        click(R.id.fix, this::fixDelivery);
    }

    @Override protected void onResume() {
        super.onResume();
        // After setup, so the permission box never appears on top of the setup page.
        if (Build.VERSION.SDK_INT >= 33 && prefs.isWelcomed() && !askedNotify
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askedNotify = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_NOTIFY);
        }
        labels();
        refresh();
    }

    @Override protected void onDestroy() {
        io.shutdown();
        voice.shutdown();
        super.onDestroy();
    }

    private void click(int id, Runnable r) { findViewById(id).setOnClickListener(v -> r.run()); }
    private void text(int id, String s) { ((TextView) findViewById(id)).setText(s); }
    private String typed(int id) { return ((EditText) findViewById(id)).getText().toString().trim(); }
    private void toast(String s) { runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_LONG).show()); }

    private void labels() {
        String t = LocalTime.of(prefs.hour(), prefs.minute()).format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH));
        text(R.id.time, "Daily alert: " + t + " (tap to change)");
        text(R.id.place_now, "Place: " + prefs.place());
        text(R.id.ai_setup, prefs.key().isEmpty() ? "Set up AI with Google" : "AI is on (tap to change)");
        findViewById(R.id.fix).setVisibility(notifyOk() && batteryOk() ? View.GONE : View.VISIBLE);
        text(R.id.fix, notifyOk() ? "Allow alerts when the phone sleeps" : "Notifications are off. Tap to turn on");
    }

    private boolean notifyOk() { return getSystemService(NotificationManager.class).areNotificationsEnabled(); }
    private boolean batteryOk() {
        return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    }

    private void fixDelivery() {
        startActivity(notifyOk()
                ? new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))
                : new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void refresh() {
        text(R.id.title, "Checking the sky…");
        io.execute(() -> {
            try {
                Forecast f = Net.forecast(prefs.lat(), prefs.lon(), prefs.place(), 15000);
                runOnUiThread(() -> showForecast(f));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    forecast = null;
                    text(R.id.title, "Could not load the forecast");
                    text(R.id.advice, "Check your internet, then tap Refresh.");
                    text(R.id.hours, "");
                });
            }
        });
    }

    void showForecast(Forecast f) {
        forecast = f;
        text(R.id.title, f.title());
        text(R.id.advice, f.advice());
        text(R.id.hours, f.table());
        ((TextView) findViewById(R.id.title)).setTextColor(getColor(f.rain() ? R.color.red_dark : R.color.blue));
    }

    private void setPlace(String name, double lat, double lon) {
        prefs.place(name, lat, lon);
        runOnUiThread(() -> { if (!isDestroyed()) { labels(); refresh(); } });
    }

    private void searchPlace() {
        String name = typed(R.id.place);
        if (name.isEmpty()) return;
        io.execute(() -> {
            try {
                JSONObject r = Net.findPlace(name);
                if (r == null) { toast("Place not found. Try a nearby bigger area."); return; }
                String region = r.optString("admin1");
                setPlace(r.getString("name") + (region.isEmpty() ? "" : ", " + region),
                        r.getDouble("latitude"), r.getDouble("longitude"));
            } catch (Exception e) { toast("Could not search. Check your internet."); }
        });
    }

    private void useLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, ASK_LOCATION);
            return;
        }
        LocationManager lm = getSystemService(LocationManager.class);
        Location last = null;
        for (String p : lm.getProviders(true)) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (last == null || l.getTime() > last.getTime())) last = l;
            } catch (SecurityException ignored) { } // provider needs precise location, which we do not ask for
        }
        if (Build.VERSION.SDK_INT >= 30 && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            Location fallback = last;
            toast("Finding your location…");
            lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, new CancellationSignal(), getMainExecutor(),
                    l -> located(l != null ? l : fallback));
        } else located(last);
    }

    private void located(Location l) {
        if (l == null) toast("Location not available. Turn on location, or type your area.");
        else setPlace("My location", l.getLatitude(), l.getLongitude());
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (code == ASK_LOCATION && ok) useLocation();
        labels();
    }

    private void listen() {
        if (prefs.key().isEmpty()) { startActivity(new Intent(this, WelcomeActivity.class)); return; }
        if (voice != null) voice.stop();
        try {
            startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask about the rain"), SPEAK);
        } catch (ActivityNotFoundException e) { toast("Voice typing is not on this phone. Install the Google app, or type."); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request != SPEAK || result != RESULT_OK || data == null) return;
        ArrayList<String> said = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (said != null && !said.isEmpty()) ask(said.get(0), true);
    }

    private void askTyped() {
        String q = typed(R.id.question);
        if (q.isEmpty()) return;
        if (prefs.key().isEmpty()) { startActivity(new Intent(this, WelcomeActivity.class)); return; }
        ((EditText) findViewById(R.id.question)).setText("");
        ask(q, false);
    }

    /** Spoken questions get a spoken answer; typed ones stay silent. */
    private void ask(String q, boolean aloud) {
        String before = String.join("\n", talk);
        showTalk("You: " + q + "\n\nAI: Thinking…");
        io.execute(() -> {
            String a;
            boolean ok = false;
            try {
                // Loaded here because the voice screen may have just reloaded the page.
                Forecast f = forecast != null ? forecast : Net.forecast(prefs.lat(), prefs.lon(), prefs.place(), 15000);
                a = Net.gemini(prefs.key(), Net.questionPrompt(f, before, q), 30000);
                ok = true;
            } catch (Net.HttpError e) { a = "Error: " + e.getMessage(); }
            catch (Exception e) { a = "Could not connect. Check your internet."; }
            String answer = a;
            boolean good = ok;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (good) {
                    talk.add("You: " + q);
                    talk.add("AI: " + answer);
                    while (talk.size() > 8) talk.remove(0);
                }
                showTalk("You: " + q + "\n\nAI: " + answer);
                if (aloud && voiceReady) voice.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "answer");
            });
        });
    }

    private void showTalk(String s) {
        text(R.id.reply, s);
        findViewById(R.id.reply).setVisibility(View.VISIBLE);
    }
}
