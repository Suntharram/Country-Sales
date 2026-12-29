package com.rainalert.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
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
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int ASK_NOTIFY = 1, ASK_LOCATION = 2;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Prefs prefs;
    private Forecast forecast;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        prefs = new Prefs(this);
        Alerts.schedule(this);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_NOTIFY);

        click(R.id.refresh, this::refresh);
        click(R.id.time, () -> new TimePickerDialog(this, (v, h, m) -> {
            prefs.time(h, m);
            Alerts.schedule(this);
            labels();
        }, prefs.hour(), prefs.minute(), false).show());
        click(R.id.save_place, this::searchPlace);
        click(R.id.gps, this::useLocation);
        click(R.id.ai_setup, this::aiSetup);
        click(R.id.ask, this::ask);
        click(R.id.test, () -> io.execute(() -> {
            if (!Alerts.check(getApplicationContext(), 15000, 20000)) toast("Could not load the forecast. Check your internet.");
        }));
        click(R.id.fix, this::fixDelivery);
    }

    @Override protected void onResume() {
        super.onResume();
        labels();
        refresh();
    }

    @Override protected void onDestroy() {
        io.shutdown();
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
        text(R.id.ai_setup, prefs.key().isEmpty() ? "AI setup" : "AI is on (tap to change)");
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
        findViewById(R.id.card).setBackgroundResource(f.rain() ? R.drawable.card_rain : R.drawable.card_dry);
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

    /** The key is typed as dots in a pop-up, and a saved key is never shown again. */
    void aiSetup() {
        EditText box = new EditText(this);
        box.setHint("Paste your Google AI Studio key");
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        FrameLayout frame = new FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        frame.setPadding(pad, pad / 2, pad, 0);
        frame.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("AI setup").setView(frame)
                .setMessage(prefs.key().isEmpty() ? "The key stays hidden, and is saved only on this phone."
                        : "A key is already saved and hidden. Paste a new one to replace it.")
                .setPositiveButton("Save", (d, w) -> saveKey(box.getText().toString().trim()))
                .setNegativeButton("Cancel", null);
        if (!prefs.key().isEmpty()) b.setNeutralButton("Remove key", (d, w) -> { prefs.key(""); labels(); });
        b.show();
    }

    private void saveKey(String key) {
        if (key.isEmpty()) return;
        toast("Checking the key…");
        io.execute(() -> {
            try {
                Net.gemini(key, "Reply with OK", 20000);
            } catch (Net.HttpError e) {
                if (e.code != 429 && e.code < 500) { toast("Key not accepted: " + e.getMessage()); return; }
            } catch (Exception e) { toast("Could not check the key. Check your internet."); return; }
            prefs.key(key);
            runOnUiThread(this::labels);
            toast("Key saved");
        });
    }

    private void ask() {
        String q = typed(R.id.question);
        Forecast f = forecast;
        if (q.isEmpty()) return;
        if (prefs.key().isEmpty()) { toast("Tap AI setup first."); return; }
        if (f == null) { toast("Load the forecast first."); return; }
        text(R.id.reply, "Thinking…");
        io.execute(() -> {
            String a;
            try { a = Net.gemini(prefs.key(), Net.questionPrompt(f, q), 30000); }
            catch (Net.HttpError e) { a = "AI error: " + e.getMessage(); }
            catch (Exception e) { a = "Could not reach the AI. Check your internet."; }
            String answer = a;
            runOnUiThread(() -> text(R.id.reply, answer));
        });
    }
}
